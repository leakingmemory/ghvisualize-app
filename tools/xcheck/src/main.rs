//! Cross-check between the ghvisualize desktop (Rust, the reference) and the
//! Kotlin phone code: it uses the desktop's own crate. See the README.
//!
//!   ghv-xcheck gen <vectors.json>            static vectors for the Kotlin tests
//!                                            (shared/src/jvmTest/resources/rust-vectors.json)
//!   ghv-xcheck desktop-offer <store> <work>  interop step 1 (desktop)
//!   ghv-xcheck desktop-accept <store> <work> interop step 3 (desktop)
//!   ghv-xcheck desktop-receive <store> <work> interop step 5 (desktop)

use std::fs;
use std::io::Write;
use std::os::unix::fs::OpenOptionsExt;
use std::path::{Path, PathBuf};
use std::time::Duration;

use anyhow::{Context, Result, bail};
use base64::Engine;
use base64::engine::general_purpose::{STANDARD, URL_SAFE_NO_PAD};
use ghvisualize::dropbox::{BlobStore, DirStore, Mailbox, S3Config, short_id};
use ghvisualize::instance_key::InstanceKey;
use ghvisualize::pairing::{self, PairingOffer};
use ghvisualize::repo_status::{
    Checks, CloneSnap, CommitSnap, Mergeable, PrSnap, RepoSnap, ReviewState, Snapshot,
};
use ghvisualize::sealed::{self, KemCert, ReceivingKeys};
use rusty_s3::{Bucket, Credentials, S3Action, UrlStyle};
use serde_json::{Value, json};
use x_wing::{Decapsulator, KeyExport};

const T: u64 = 1_800_000_000;

fn hex(b: &[u8]) -> String {
    b.iter().map(|x| format!("{x:02x}")).collect()
}

fn seq(start: u8) -> [u8; 32] {
    std::array::from_fn(|i| start.wrapping_add(i as u8))
}

fn write_private(path: &Path, data: &[u8]) -> Result<()> {
    let _ = fs::remove_file(path);
    let mut f = fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .mode(0o600)
        .open(path)?;
    f.write_all(data)?;
    Ok(())
}

fn fresh_dir(p: &Path) -> Result<PathBuf> {
    let _ = fs::remove_dir_all(p);
    fs::create_dir_all(p)?;
    fs::set_permissions(p, std::os::unix::fs::PermissionsExt::from_mode(0o700))?;
    Ok(p.to_path_buf())
}

/// An instance key from fixed seeds, through the public file format.
fn instance_from_seeds(dir: &Path, ed: [u8; 32], ml: [u8; 32]) -> Result<InstanceKey> {
    let path = dir.join("instance_key");
    let text = format!(
        "ghvisualize-instance-key-v1\ncreated test\ned25519-seed {}\nml-dsa-65-seed {}\n",
        STANDARD.encode(ed),
        STANDARD.encode(ml)
    );
    write_private(&path, text.as_bytes())?;
    InstanceKey::load(&path)
}

fn put_string(out: &mut Vec<u8>, b: &[u8]) {
    out.extend_from_slice(&(b.len() as u32).to_be_bytes());
    out.extend_from_slice(b);
}

/// A receiving key from a fixed seed, written as a key file and loaded
/// through ReceivingKeys (which checks it belongs to `instance`).
fn receiving_keys_from_seed(
    dir: &Path,
    instance: &InstanceKey,
    seed: [u8; 32],
    created: u64,
) -> Result<ReceivingKeys> {
    let dk = x_wing::DecapsulationKeyRejectNonContrib::from(seed);
    let public = dk.encapsulation_key().to_bytes().to_vec();
    let expires = created + 14 * 24 * 3600;
    let mut body = Vec::new();
    put_string(&mut body, b"ghvisualize-kem-cert-v1");
    put_string(&mut body, &public);
    body.extend_from_slice(&created.to_be_bytes());
    body.extend_from_slice(&expires.to_be_bytes());
    let sig = instance.sign(&body);
    let mut cert = body.clone();
    put_string(&mut cert, &sig);
    let cert = KemCert::from_bytes(&cert)?;
    let kem = fresh_dir(&dir.join("kem"))?;
    let text = format!(
        "ghvisualize-kem-key-v1\nseed {}\ncert {}\n",
        STANDARD.encode(seed),
        STANDARD.encode(cert.to_bytes())
    );
    write_private(
        &kem.join(format!("{created}-{}.key", hex(&cert.key_id()[..4]))),
        text.as_bytes(),
    )?;
    let keys = ReceivingKeys::load_or_rotate_in(&kem, instance, created)?;
    if keys.len() != 1 || keys.current() != &cert {
        bail!("the fixed receiving key was not loaded as the current one");
    }
    Ok(keys)
}

/// A repository status with every field: the snapshot of the desktop's
/// `phone_sync.rs` test (REPOS_VECTOR), which the Kotlin `ReposTest` parses.
fn sample_snapshot() -> Snapshot {
    Snapshot {
        at: 1_800_000_000,
        repos: vec![
            RepoSnap {
                name: "o/app".into(),
                url: "https://github.com/o/app".into(),
                path: "/home/u/src/app".into(),
                fetched_at: 1_799_999_990,
                error: None,
                default_branch: "master".into(),
                open_prs: 2,
                prs: vec![
                    PrSnap {
                        number: 7,
                        title: "Fix the \"flaky\" test ✓".into(),
                        author: "alice".into(),
                        draft: false,
                        review: Some(ReviewState::ChangesRequested),
                        checks: Some(Checks::Failure),
                        mergeable: Mergeable::Mergeable,
                        branch: "fix-flaky".into(),
                        updated_at: 1_799_990_000,
                    },
                    PrSnap {
                        number: 8,
                        title: "Bump serde".into(),
                        author: "dependabot[bot]".into(),
                        draft: true,
                        review: None,
                        checks: None,
                        mergeable: Mergeable::Conflicting,
                        branch: "deps".into(),
                        updated_at: 1_799_980_000,
                    },
                ],
                commits: vec![CommitSnap {
                    oid: "f728ddc01234".into(),
                    title: "Select and copy text".into(),
                    author: "sigsegv".into(),
                    at: 1_799_970_000,
                    checks: Some(Checks::Success),
                }],
                local: Some(CloneSnap {
                    branch: "master".into(),
                    upstream: Some("origin/master".into()),
                    ahead: 1,
                    behind: 2,
                    dirty: 3,
                    last_fetch: Some(1_799_900_000),
                    error: None,
                }),
            },
            RepoSnap {
                name: "ghe.example.com:o/lib".into(),
                url: "https://ghe.example.com/o/lib".into(),
                path: "/home/u/src/lib".into(),
                fetched_at: 1_799_999_990,
                error: Some("HTTP 502".into()),
                open_prs: 4,
                local: Some(CloneSnap {
                    error: Some("not a git repository".into()),
                    ..CloneSnap::default()
                }),
                ..RepoSnap::default()
            },
        ],
    }
}

fn generate(out: &Path) -> Result<()> {
    let work = fresh_dir(&std::env::temp_dir().join("ghv-xcheck-gen"))?;
    let ddir = fresh_dir(&work.join("desktop"))?;
    let pdir = fresh_dir(&work.join("phone"))?;
    let desktop = instance_from_seeds(&ddir, seq(0x00), seq(0x20))?;
    let phone = instance_from_seeds(&pdir, seq(0x60), seq(0x80))?;
    let dkeys = receiving_keys_from_seed(&ddir, &desktop, seq(0x40), T)?;
    let pkeys = receiving_keys_from_seed(&pdir, &phone, seq(0xa0), T)?;

    let signed_msg = b"hello ghvisualize";
    let mut v = serde_json::Map::new();
    let ident = |k: &InstanceKey, ed: u8, ml: u8, kem: u8, keys: &ReceivingKeys| {
        json!({
            "ed25519_seed": hex(&seq(ed)),
            "mldsa65_seed": hex(&seq(ml)),
            "kem_seed": hex(&seq(kem)),
            "blob_b64": STANDARD.encode(k.public().to_blob()),
            "fingerprint": k.public().fingerprint(),
            "short_id": short_id(k.public()),
            "line": k.public().to_line("ghvisualize"),
            "signature_b64": STANDARD.encode(k.sign(signed_msg)),
            "cert_b64": STANDARD.encode(keys.current().to_bytes()),
            "cert_key_id": hex(&keys.current().key_id()),
        })
    };
    v.insert("signed_message".into(), json!(String::from_utf8_lossy(signed_msg)));
    v.insert("t".into(), json!(T));
    v.insert("desktop".into(), ident(&desktop, 0x00, 0x20, 0x40, &dkeys));
    v.insert("phone".into(), ident(&phone, 0x60, 0x80, 0xa0, &pkeys));

    // Sealed messages, both ways (Rust seals; Kotlin must open).
    let pcert = pkeys.current().clone();
    let pek = pcert.verify(phone.public(), T)?;
    let to_phone = sealed::seal(&desktop, &pcert, &pek, "hello phone ✓".as_bytes(), T)?;
    let opened = sealed::open(&pkeys, desktop.public(), &to_phone)?;
    let dcert = dkeys.current().clone();
    let dek = dcert.verify(desktop.public(), T)?;
    let to_desktop = sealed::seal(&phone, &dcert, &dek, b"hello desktop", T + 5)?;
    v.insert(
        "sealed_to_phone".into(),
        json!({"b64": STANDARD.encode(&to_phone), "plaintext": "hello phone ✓", "sent_at": T,
               "message_id": hex(&opened.message_id)}),
    );
    v.insert(
        "sealed_to_desktop".into(),
        json!({"b64": STANDARD.encode(&to_desktop), "plaintext": "hello desktop", "sent_at": T + 5}),
    );

    // Pairing: an offer with a fixed secret, the desktop's key object and the
    // phone's request (deterministic: HMAC and deterministic signatures).
    let secret = seq(0xc0);
    let uri_in = format!(
        "ghvisualize-pair:1?e=https%3A%2F%2Fs3.eu-north-1.amazonaws.com&r=eu-north-1&b=my-bucket&ps=0&p=ghvisualize%2F00112233445566778899aabbccddeeff&fp={}&s={}&ak=AKIDPHONE&sk=phone%2Fsecret%2Bx+y",
        URL_SAFE_NO_PAD.encode(desktop.public().fingerprint_bytes()),
        URL_SAFE_NO_PAD.encode(secret)
    );
    let offer = PairingOffer::from_uri(&uri_in)?;
    let store_dir = fresh_dir(&work.join("store"))?;
    let store = DirStore::new(&store_dir);
    pairing::publish_offer(&store, &offer, &desktop)?;
    pairing::make_request(&store, &offer, &phone)?;
    let key_object = format!("{}/keys/{}.pub", offer.prefix, short_id(desktop.public()));
    let req_object = format!("{}/pairing/{}.req", offer.prefix, short_id(phone.public()));
    let key_file = store.get(&key_object)?.context("no key object")?;
    let req = store.get(&req_object)?.context("no request")?;
    let found = pairing::find_requests(&store, &offer)?;
    if found.len() != 1 || &found[0].phone != phone.public() {
        bail!("the desktop does not accept its own request");
    }
    v.insert(
        "pairing".into(),
        json!({
            "uri_in": uri_in,
            "uri_out": offer.to_uri(),
            "secret": hex(&secret),
            "key_object": key_object,
            "key_file": String::from_utf8(key_file)?,
            "request_object": req_object,
            "request_b64": STANDARD.encode(&req),
        }),
    );

    // The repository status message, as the desktop's phone sync sends it.
    v.insert(
        "repos_message".into(),
        json!(String::from_utf8(ghvisualize::phone_sync::repos_message(
            &sample_snapshot()
        ))?),
    );

    // Presigned URLs from rusty-s3 at a fixed time.
    let creds = Credentials::new("AKIDEXAMPLE", "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY");
    let time = jiff::Timestamp::from_second(T as i64)?;
    let exp = Duration::from_secs(120);
    let mut urls = Vec::new();
    for (endpoint, style, bucket, region) in [
        ("https://s3.eu-north-1.amazonaws.com", false, "my-bucket", "eu-north-1"),
        ("http://localhost:9000", true, "my-bucket", "us-east-1"),
        ("https://minio.example.com:9443", true, "my.dotted.bucket", "auto"),
    ] {
        let b = Bucket::new(
            endpoint.parse()?,
            if style { UrlStyle::Path } else { UrlStyle::VirtualHost },
            bucket.to_string(),
            region.to_string(),
        )?;
        let key = "ghvisualize/00112233445566778899aabbccddeeff/to-0123456789abcdef0123456789abcdef/a b+c.bin";
        let mut list = b.list_objects_v2(Some(&creds));
        list.with_prefix("ghvisualize/00112233445566778899aabbccddeeff/to-0123456789abcdef0123456789abcdef/");
        let mut list2 = b.list_objects_v2(Some(&creds));
        list2.with_prefix("ghvisualize/x/");
        list2.with_continuation_token("1ueGcxLPRx1Tr/XYExHnhbYLgveDs2J/wm36Hy4vbOwM=");
        urls.push(json!({
            "endpoint": endpoint, "path_style": style, "bucket": bucket, "region": region,
            "key": key,
            "put": b.put_object(Some(&creds), key).sign_with_time(exp, &time).as_str(),
            "get": b.get_object(Some(&creds), key).sign_with_time(exp, &time).as_str(),
            "delete": b.delete_object(Some(&creds), key).sign_with_time(exp, &time).as_str(),
            "list": list.sign_with_time(exp, &time).as_str(),
            "list_token": list2.sign_with_time(exp, &time).as_str(),
        }));
    }
    v.insert("presigned".into(), json!({"t": T, "expires": 120,
        "access_key": "AKIDEXAMPLE", "secret_key": "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY",
        "urls": urls}));

    fs::write(out, serde_json::to_string_pretty(&Value::Object(v))?)?;
    let _ = fs::remove_dir_all(&work);
    eprintln!("wrote {}", out.display());
    Ok(())
}

fn dummy_config() -> S3Config {
    S3Config {
        endpoint: "https://s3.eu-north-1.amazonaws.com".into(),
        region: "eu-north-1".into(),
        bucket: "my-bucket".into(),
        path_style: false,
        access_key: "AKIDDESKTOP".into(),
        secret_key: "unused".into(),
    }
}

fn desktop_mailbox<'a>(
    store: &Path,
    work: &Path,
    me: &'a InstanceKey,
    keys: &'a ReceivingKeys,
) -> Result<Mailbox<'a, DirStore>> {
    let offer = PairingOffer::from_uri(fs::read_to_string(work.join("offer.uri"))?.trim())?;
    let peers = pairing::load_peers(&work.join("peers.json"))?;
    let peer = peers.first().context("no paired phone")?;
    Ok(Mailbox::new(
        DirStore::new(store),
        &offer.prefix,
        me,
        keys,
        peer.key()?,
        work.join("seen.json"),
    ))
}

fn main() -> Result<()> {
    let args: Vec<String> = std::env::args().collect();
    let now = sealed::now();
    match args.get(1).map(String::as_str) {
        Some("gen") => generate(Path::new(&args[2])),
        Some("desktop-offer") => {
            let (store, work) = (PathBuf::from(&args[2]), PathBuf::from(&args[3]));
            fs::create_dir_all(&work)?;
            let me = InstanceKey::load_or_create_in(&work.join("desktop"))?;
            let offer = PairingOffer::new(&dummy_config(), &me, None)?;
            pairing::publish_offer(&DirStore::new(&store), &offer, &me)?;
            fs::write(work.join("offer.uri"), offer.to_uri())?;
            println!("desktop {}", me.public().fingerprint());
            Ok(())
        }
        Some("desktop-accept") => {
            let (store, work) = (PathBuf::from(&args[2]), PathBuf::from(&args[3]));
            let me = InstanceKey::load_or_create_in(&work.join("desktop"))?;
            let offer =
                PairingOffer::from_uri(fs::read_to_string(work.join("offer.uri"))?.trim())?;
            let s = DirStore::new(&store);
            let found = pairing::find_requests(&s, &offer)?;
            if found.len() != 1 {
                bail!("expected one pairing request, found {}", found.len());
            }
            let peer = pairing::accept(&s, &offer, &found[0], "Phone", &work.join("peers.json"))?;
            println!("accepted phone {}", peer.fingerprint);
            let keys = ReceivingKeys::load_or_rotate_in(&work.join("desktop/kem"), &me, now)?;
            let mb = desktop_mailbox(&store, &work, &me, &keys)?;
            mb.publish_cert()?;
            let text = args.get(4).cloned().unwrap_or_else(|| {
                r#"{"v":1,"type":"text","body":"hello from the desktop"}"#.to_string()
            });
            mb.send(text.as_bytes(), now)?;
            println!("sent {} bytes", text.len());
            Ok(())
        }
        Some("desktop-receive") => {
            let (store, work) = (PathBuf::from(&args[2]), PathBuf::from(&args[3]));
            let me = InstanceKey::load_or_create_in(&work.join("desktop"))?;
            let keys = ReceivingKeys::load_or_rotate_in(&work.join("desktop/kem"), &me, now)?;
            let mb = desktop_mailbox(&store, &work, &me, &keys)?;
            let got = mb.receive(now)?;
            for m in &got.messages {
                println!("received: {}", String::from_utf8_lossy(&m.plaintext));
            }
            for r in &got.rejected {
                println!("rejected: {r}");
            }
            if got.messages.is_empty() || !got.rejected.is_empty() {
                bail!("expected messages and no rejections");
            }
            Ok(())
        }
        _ => bail!("usage: gen <out> | desktop-offer|desktop-accept|desktop-receive <store> <work>"),
    }
}

# ghvisualize for Android

A phone companion for [ghvisualize](https://github.com/leakingmemory/ghvisualize),
the desktop app: it pairs with a desktop by scanning a QR code and exchanges
end-to-end sealed messages with it through an S3-compatible bucket (the
desktop's "drop-box"). The bucket is untrusted: everything in it is signed,
and messages are encrypted to the recipient.

Kotlin Multiplatform: the protocol, crypto and S3 client are shared code
(tested on the JVM); the app is Jetpack Compose.

## Status

- Pairing (scan or paste the code, pin the desktop's key, pairing request,
  waiting for the desktop to trust the phone): implemented to the desktop's
  formats.
- Sealed message exchange (receiving-key certificates, rotation, sealing,
  opening, replay protection): implemented to the desktop's formats.
- Questions, conversations and notes on the phone, with answer, reply and
  dismiss actions: implemented on the phone side. **The desktop does not
  send or receive any messages over the drop-box yet**; see
  [What the desktop needs](#what-the-desktop-needs).
- Polling happens while the app is in the foreground: every 5 s while
  waiting for the desktop, then every 20 s. There is no background polling
  (WorkManager) yet.
- Tested on the JVM (54 tests) and as Android host tests (48). A live round
  trip with the desktop's own Rust code worked, through a folder used as the
  bucket (see [Cross-checks](#cross-checks-with-the-desktops-code)).
- The app compiles, but the APK has not been packaged and the app has not
  been run on a device or emulator yet.

## Building

Requirements: JDK 21 and the Android SDK (compileSdk 37, min SDK 26).
`local.properties` (not committed) names the SDK:

```properties
sdk.dir=/path/to/Android/Sdk
```

`gradle/wrapper/gradle-wrapper.properties` pins Gradle 9.6.0. If `gradlew`
is missing, create it once with `gradle wrapper`; Android Studio does not
need it.

```sh
./gradlew :shared:jvmTest                # protocol, crypto, S3 and pairing tests on the JVM
./gradlew :shared:allTests               # the same, for every target that runs host tests
./gradlew :shared:testAndroidHostTest    # the shared tests as Android host tests
./gradlew :androidApp:assembleDebug      # androidApp/build/outputs/apk/debug/
./gradlew build                          # everything
```

The versions are in `gradle/libs.versions.toml`: Gradle 9.6, AGP 9.5,
Kotlin 2.5, Compose BOM 2026.09 (Compose 1.12), BouncyCastle 1.87, CameraX
1.7 and ZXing 3.6. Compose BOM 2026.11 and later (Compose 1.13) need
compileSdk 37.1. To use them, install that platform and raise `compileSdk`.

## Architecture

```
shared/                       Kotlin Multiplatform library (targets: jvm, android)
  commonMain/
    wire/       the desktop's binary format (SSH-style strings), hex/base64, UTC dates
    crypto/     CryptoPrimitives (interface), X-Wing KEM
    identity/   InstanceKey / PublicKey: Ed25519 + ML-DSA-65 hybrid, fingerprints
    sealed/     KemCert, receiving keys and rotation, Sealed.seal/open
    dropbox/    BlobStore, Mailbox (object layout), SeenIds (replay protection)
    s3/         SigV4 presigning, S3Store, endpoint and bucket-name checks
    pairing/    PairingOffer (the QR code), pairing request, fetching the desktop's key
    protocol/   message payloads (Envelope) and the desktop's Question/Conversation models
    phone/      PhoneState (everything the phone keeps) and PhoneClient (pair, poll, send)
  jvmSharedMain/   (shared by jvm and android)
    BouncyCastleCrypto, UrlConnectionTransport (HTTP), DirBlobStore (a folder as the bucket)
  androidMain/
    KeystoreBox / EncryptedFile: the state, encrypted with an Android Keystore key
  commonTest/    unit tests and test vectors; jvmTest/: cross-checks with the Rust code
androidApp/                   Compose UI: home (list), item detail, pairing, scanner, settings
tools/xcheck/                 Rust tool: vectors and interop runs with the desktop's own crate
```

The desktop's Rust source is the reference. Each Kotlin file names its Rust
counterpart, and the formats match byte for byte:

| What | Desktop (Rust) | Phone (Kotlin) |
|---|---|---|
| Instance key: Ed25519 + ML-DSA-65; signature = both halves; context `ghvisualize-instance-key-v1`; fingerprint = SHA-256 of the key blob | `instance_key.rs` | `identity/InstanceKey.kt` |
| X-Wing (X25519 + ML-KEM-768), draft-connolly-cfrg-xwing-kem as the `x-wing` 0.1 crate does it; non-contributory X25519 refused | `x-wing` crate | `crypto/XWing.kt` |
| Receiving-key certificates, rotation (7 days), keep (30 days), validity (14 days) | `sealed.rs` | `sealed/Sealed.kt` |
| Sealed message: X-Wing → HKDF-SHA256 → ChaCha20-Poly1305 (zero nonce, header as AAD), signed by the sender | `sealed.rs` | `sealed/Sealed.kt` |
| `<prefix>/certs/<id>.cert`, `<prefix>/to-<id>/<random>.bin`, seen ids | `dropbox.rs` | `dropbox/Mailbox.kt` |
| S3 through presigned SigV4 URLs (120 s, `UNSIGNED-PAYLOAD`), ListObjectsV2 with `encoding-type=url` | `dropbox.rs`, rusty-s3 | `s3/SigV4.kt`, `s3/S3.kt` |
| `ghvisualize-pair:1?e=…&r=…&b=…&ps=…&p=…&fp=…&s=…[&ak=…&sk=…]`, `<prefix>/keys/<id>.pub`, `<prefix>/pairing/<id>.req` with HMAC-SHA256 under the one-time secret | `pairing.rs` | `pairing/Pairing.kt` |

The crypto comes from BouncyCastle's lightweight API (no JCA provider);
X-Wing, the signatures' hybrid and the sealing are common code on top of it.

### What the phone keeps, and where

`PhoneState` holds the instance key's seeds, the receiving keys, the bucket
settings and keys, the pinned desktop key, the accepted message ids and the
messages. The app keeps it as one file (`files/state.bin`), encrypted with
AES-256-GCM under a key in the Android Keystore. The key never leaves the
Keystore, so a copy of the file is useless elsewhere. Backups are off: a
backup could not be decrypted anyway. `toString()` of anything holding
secrets leaves them out, and error messages never include keys or signed
URLs. The app writes no logs.

S3 access goes through the `S3Authorizer` interface. Today it is
`SigV4Authorizer`, which presigns with the phone's own key pair. A
presigned-URL mode, where the phone gets URLs from elsewhere and holds no
keys, can be added as another implementation.

QR scanning uses CameraX plus ZXing, not ML Kit. ZXing is Apache-2.0 and
needs no Google Play services, so the app also works on de-Googled phones
and could go to F-Droid. The code is a plain QR code in good light, which
ZXing reads well. If there is no camera, paste the code: the desktop copies
it as text ("Copy the code as text").

## Pairing

1. **Bucket keys for the phone.** Create a separate key pair for the phone,
   limited to the bucket and ideally to the `ghvisualize/` folder. With AWS,
   that is an IAM user with a policy like this:

   ```json
   {
     "Version": "2012-10-17",
     "Statement": [
       { "Effect": "Allow", "Action": ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"],
         "Resource": "arn:aws:s3:::BUCKET/ghvisualize/*" },
       { "Effect": "Allow", "Action": "s3:ListBucket", "Resource": "arn:aws:s3:::BUCKET",
         "Condition": { "StringLike": { "s3:prefix": "ghvisualize/*" } } }
     ]
   }
   ```

   Either type these keys into the desktop's **Phone access key / Phone secret key**,
   which puts them into the QR code (treat the code like a password), or enter
   them in the phone's pairing screen when the code carries none.
2. **Desktop:** Settings → Phone pairing… → **Show pairing code**.
3. **Phone:** Pair → **Scan pairing code**. The phone:
   - fetches `<prefix>/keys/<id>.pub` and checks it against the fingerprint
     in the code, which pins the desktop's key;
   - drops its pairing request at `<prefix>/pairing/<id>.req`;
   - publishes its receiving-key certificate at `<prefix>/certs/<id>.cert`.
4. **Desktop:** a phone appears under "A phone answered the code". Compare its
   fingerprint with the one the phone's pairing screen shows, then press
   **Trust this phone**. The desktop then publishes its own receiving-key
   certificate. When the phone sees that certificate and it verifies, it
   shows itself as paired. If the desktop rejects the request (deletes it),
   the phone says so.

## Messages

A sealed message's plaintext is UTF-8 JSON with a `type` (`protocol/Envelope.kt`).
The desktop does not define this yet, so this is the phone's proposal:

| Direction | Payload |
|---|---|
| desktop → phone | `{"v":1,"type":"question","question":{…question.rs JSON…}}`, sent again whenever the question changes |
| desktop → phone | `{"v":1,"type":"conversation","conversation":{…conversation.rs JSON…}}`, sent again when an agent replies or reports |
| either way | `{"v":1,"type":"text","body":"…"}` |
| phone → desktop | `{"v":1,"type":"answer","question_id":"q3","status":"answered"\|"declined","choices":[…],"text":"…"}` |
| phone → desktop | `{"v":1,"type":"reply","body":"…","conversation_id":"t3"}` (the user asks further) |
| phone → desktop | `{"v":1,"type":"dismiss","conversation_id":"t3"}` |

The phone keeps one item per question id and conversation id, the newest
by `sent_at`. It parses the desktop's JSON as serde writes it (snake_case
fields, kebab-case enums) and ignores unknown fields. Anything that is not
such JSON is shown as text.

## What the desktop needs

Today the desktop (ghvisualize 0.2.0) pairs, and on **Trust this phone** it
publishes its receiving-key certificate once. Nothing in it calls
`Mailbox::send` or `Mailbox::receive` yet. For the phone to be useful, the
desktop needs:

1. **A drop-box sync for each paired phone** (`peers.json`), for example in
   the app's main loop or in `ghvisualize-agent`, using the existing
   `Mailbox::new(S3Store::new(&S3Config::load(..)), &peer.prefix, &me, &keys, peer.key()?, seen_path)`.
2. **Keeping its receiving key current.** It should call
   `ReceivingKeys::load_or_rotate` and `publish_cert` when the key rotates,
   or at least every few days. A certificate is valid for 14 days, and the
   desktop publishes one only when accepting a phone. After that the phone's
   sends fail with "the receiving key expired".
3. **Sending** the payloads above. That means a `question` when an agent asks
   (`ghvisualize-agent ask`) or a question changes, and a `conversation` when
   an agent replies or reports on one.
4. **Receiving** and applying the phone's messages: `answer` via
   `question::update` (`set_answer`, after `check_answer`), `reply` as a user
   message via `conversation::update`, and `dismiss` (set `status` to
   `dismissed`).
5. Optionally, a way to remove a phone (from `peers.json` and its folder in
   the bucket).

No change to the pairing or the sealed formats is needed: the phone
implements them as they are.

## Cross-checks with the desktop's code

The tests include the cases of AWS's published SigV4 vectors (the
aws-c-auth v4 suite, the AWS docs' key derivation and S3 presigned-URL
examples, and rusty-s3's ListObjectsV2 vector), signed with keys generated
from a seed and checked against an independent reference implementation
that reproduces those published vectors; the X-Wing spec's vectors (as
shipped with the `x-wing` crate); and RFC known-answer tests for the
primitives.

`tools/xcheck` uses the desktop's own crate (a path dependency: adjust it to
your clone) to produce vectors from fixed seeds:

```sh
cd tools/xcheck
cargo run -- gen ../../shared/src/jvmTest/resources/rust-vectors.json
cd ../.. && ./gradlew :shared:jvmTest --tests '*RustVectorsTest*'
```

`RustVectorsTest` checks the following against those vectors: identities,
fingerprints and deterministic signatures, byte-identical certificates and
pairing requests, opening messages the Rust code sealed, the pairing URI,
and presigned URLs identical to rusty-s3's. Without the file, the test is
skipped.

A live interop run uses a folder as the bucket, which both sides can use
(the desktop's `DirStore`):

```sh
X=tools/xcheck; STORE=/tmp/ghv-store; WORK=/tmp/ghv-work
(cd $X && cargo run -- desktop-offer $STORE $WORK)
GHV_INTEROP_STEP=phone-pair GHV_INTEROP_STORE=$STORE GHV_INTEROP_WORK=$WORK ./gradlew :shared:jvmTest --tests '*InteropStepTest*' --rerun
(cd $X && cargo run -- desktop-accept $STORE $WORK)
GHV_INTEROP_STEP=phone-poll GHV_INTEROP_STORE=$STORE GHV_INTEROP_WORK=$WORK ./gradlew :shared:jvmTest --tests '*InteropStepTest*' --rerun
(cd $X && cargo run -- desktop-receive $STORE $WORK)
```

## Known differences and limits

- Ed25519 verification is BouncyCastle's. ed25519-dalek's `verify_strict`
  also refuses small-order R and A points. Honest signatures verify the same
  on both sides.
- Release builds are not minified yet (BouncyCastle keep rules not worked out).
- Markdown in question bodies is shown as plain text.
- No license file yet.

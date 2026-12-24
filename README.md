# ghvisualize for Android

A phone companion for [ghvisualize](https://github.com/leakingmemory/ghvisualize),
the desktop app: it pairs with one or more desktops, each by scanning a QR
code, and exchanges end-to-end sealed messages with them through an
S3-compatible bucket (the desktop's "drop-box"). The bucket is untrusted:
everything in it is signed, and messages are encrypted to the recipient.

Kotlin Multiplatform: the protocol, crypto and S3 client are shared code
(tested on the JVM); the app is Jetpack Compose.

## Status

- Pairing (scan or paste the code, pin the desktop's key, pairing request,
  waiting for the desktop to trust the phone): implemented to the desktop's
  formats.
- **Several desktops:** the phone can be paired with any number, and one is
  open at a time. With more than one, a selection box at the top of the home
  screen shows which, and switches; everything in the app is about that one.
  The box also says when another desktop has something unread (see
  [Several desktops](#several-desktops)).
- Sealed message exchange (receiving-key certificates, rotation, sealing,
  opening, replay protection): implemented to the desktop's formats.
- Questions, conversations and notes on the phone, with answer, reply and
  dismiss actions. The desktop sends and applies them with its phone sync
  (see [What the desktop does](#what-the-desktop-does)). The home screen lists
  what is open: a finished question or conversation goes from the list once
  the desktop says so, and until then says that it waits (see
  [The list](#the-list)).
- **Repositories** (read-only): the status of the repositories the desktop
  monitors. From the home screen's "Repositories" card: one card per
  repository with badges (open pull requests, failing CI, conflicts, the
  default branch's CI, uncommitted files, ahead/behind), a **Failing** filter
  that lists only pull requests with failing checks or conflicts and
  default branches whose latest commit failed, and, behind a tap, a
  repository's pull requests (author, review, CI, conflicts; tap one for its
  branch and a GitHub link), its local clone and its recent commits. The
  status shows how old it is.
- **Drafts:** the questions and tasks for agents that you have not sent, on a
  screen of their own (the home screen's "Drafts" card), marked DRAFT and
  apart from what waits for you or for agents. Read one, change its text and
  kind, send it to the agents or delete it, and write a new question or task,
  about one of the desktop's repositories if you like, to keep as a draft or
  send at once. A draft's files, pull request, lines and agent are shown and
  stay as they are; change those on the desktop. What the desktop has not
  confirmed says so ("NOT ON THE DESKTOP YET") and is kept on the phone, also
  without a connection. Needs a desktop that has drafts for phones (see
  [Drafts](#drafts)).
- Polling happens while the app is in the foreground: the open desktop every
  5 s while waiting for it to trust the phone, then every 20 s, and the
  others every 60 s. There is no background polling (WorkManager) yet.
- Tested on the JVM (112 tests) and as Android host tests (105). Live round
  trips with the desktop's own Rust code worked, also with two desktops,
  through a folder used as the bucket (see
  [Cross-checks](#cross-checks-with-the-desktops-code)).
- The app compiles, but the APK has not been packaged here and the app has
  not been run on a device or emulator yet.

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
    protocol/   message payloads (Envelope), the desktop's Question/Conversation models,
                the repository status (Repos.kt), the drafts (Drafts.kt)
    phone/      PhoneState (everything the phone keeps: its identity and the desktops),
                Desktop (everything of one desktop), PhoneClient (pair, poll, send: always
                for one desktop) and Drafts (the desktop's drafts with what was done to them here)
  jvmSharedMain/   (shared by jvm and android)
    BouncyCastleCrypto, UrlConnectionTransport (HTTP), DirBlobStore (a folder as the bucket),
    phone/Phone (the state while the app runs: saving, several operations at once)
  androidMain/
    KeystoreBox / EncryptedFile: the state, encrypted with an Android Keystore key
  commonTest/    unit tests and test vectors; jvmSharedTest/: with threads;
                 jvmTest/: cross-checks with the Rust code
androidApp/                   Compose UI: home (list), item detail, repositories, drafts,
                              pairing, scanner, settings
tools/xcheck/                 Rust tool: vectors and interop runs with the desktop's own crate
```

The desktop's Rust source is the reference. Each Kotlin file names its Rust
counterpart, and the formats match byte for byte:

| What | Desktop (Rust) | Phone (Kotlin) |
|---|---|---|
| Instance key: Ed25519 + ML-DSA-65; signature = both halves; context `ghvisualize-instance-key-v1`; fingerprint = SHA-256 of the key blob | `instance_key.rs` | `identity/InstanceKey.kt` |
| X-Wing (X25519 + ML-KEM-768), draft-connolly-cfrg-xwing-kem as the `x-wing` 0.1 crate does it; non-contributory X25519 refused | `x-wing` crate | `crypto/XWing.kt` |
| Receiving-key certificates, rotation (7 days), keep (30 days; the phone longer if a desktop was out of reach), validity (14 days) | `sealed.rs` | `sealed/Sealed.kt` |
| Sealed message: X-Wing → HKDF-SHA256 → ChaCha20-Poly1305 (zero nonce, header as AAD), signed by the sender | `sealed.rs` | `sealed/Sealed.kt` |
| `<prefix>/certs/<id>.cert`, `<prefix>/to-<id>/<random>.bin`, seen ids | `dropbox.rs` | `dropbox/Mailbox.kt` |
| S3 through presigned SigV4 URLs (120 s, `UNSIGNED-PAYLOAD`), ListObjectsV2 with `encoding-type=url` | `dropbox.rs`, rusty-s3 | `s3/SigV4.kt`, `s3/S3.kt` |
| `ghvisualize-pair:1?e=…&r=…&b=…&ps=…&p=…&fp=…&s=…[&ak=…&sk=…]`, `<prefix>/keys/<id>.pub`, `<prefix>/pairing/<id>.req` with HMAC-SHA256 under the one-time secret | `pairing.rs` | `pairing/Pairing.kt` |
| Message payloads (below) | `phone_sync.rs` | `protocol/Envelope.kt` |
| Questions and conversations | `question.rs`, `conversation.rs` | `protocol/Models.kt` |
| Repository status | `repo_status.rs` | `protocol/Repos.kt` |
| Drafts | `phone_drafts.rs` | `protocol/Drafts.kt`, `phone/Drafts.kt` |

The crypto comes from BouncyCastle's lightweight API (no JCA provider);
X-Wing, the signatures' hybrid and the sealing are common code on top of it.

### What the phone keeps, and where

`PhoneState` holds the instance key's seeds and a `Desktop` for each paired
desktop: its pinned key, your name for it, the bucket settings and keys, the
receiving keys, the accepted message ids, the messages, and what you did with
drafts until the desktop did it. The app keeps it as one file
(`files/state.bin`), encrypted with AES-256-GCM under a key in the Android
Keystore. The key never leaves the Keystore, so a copy of the file is useless
elsewhere. Backups are off: a backup could not be decrypted anyway.
`toString()` of anything holding secrets leaves them out, and error messages
never include keys or signed URLs. The app writes no logs.

- **From the app for one desktop.** Its file (format 1) is read as a state
  with that desktop: identity, receiving keys, pairing, bucket keys, accepted
  ids, messages and drafts stay, so nothing needs to be paired again. The file
  changes to format 2 with the first change after that, such as a new message.
- **Going back to that app** does not work without pairing again. It finds
  its identity in the new file, but no pairing. As long as nothing is saved
  there (pairing, Settings) the file stays, and the newer app goes on with it;
  once something is, the desktops are gone from it.
- **A file that cannot be read** (damaged, from a newer app, or its Keystore
  key is missing) is never replaced by itself: the app says so, does nothing
  else, and offers to try again or to start afresh. Starting afresh keeps the
  file as `state.bin.unreadable-<time>`.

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

## Several desktops

The phone has one identity for all desktops, and pairs with each as above
(**Pair**, or "Pair another desktop…" in the selection box). The new one is
open then; the others stay.

- **Kept apart.** Ids such as `q3` or `t2` exist on every desktop, so all that
  belongs to one is in its `Desktop`, and `PhoneClient` only ever gets one.
  What you do on a screen names the desktop the screen was about: it is done
  there, also when it finishes after you opened another one. If it fails, the
  message says for which desktop. Opening another desktop closes the screens
  of the one before; a text you were typing stays with its desktop.
- **At the same time.** `Phone` runs one operation at a time for each desktop
  and those of different ones side by side. A bucket out of reach holds up only
  its own desktop; the selection box shows the error with that desktop. Desktops
  can share a bucket (each pairing has its own folder) or not.
- **Names.** Desktops do not send one: the pairing code has none, and the
  comment in every desktop's key line is `ghvisualize`. Until you name a desktop
  (**Pair** screen, only on this phone) it is called by the start of its
  fingerprint, which the selection box shows beside the name too.
- **The ones that are not open** are polled as well, less often. They must be:
  a desktop seals only to a certificate that is less than 14 days old, and
  would stop sending after that. Each desktop has its own receiving keys on the
  phone. A key goes when it is 30 days old and the desktop's messages were
  taken; if the desktop cannot be reached, only after 44 days (14 + 30), when
  every message sealed to it would be refused as too old anyway.
- **Pairing again** with a desktop that is there already (the same key) updates
  its entry. The messages stay, because the desktop does not send again what it
  sent this phone before, and so do the accepted ids, so that nothing can be
  replayed. Until the desktop trusts the phone again it uses the old folder, so
  the phone still takes messages from there, up to 10 minutes after that, and
  moves what the desktop had not taken to the new folder. Meanwhile it cannot
  send anything; what you did with drafts goes out afterwards.
- **Unpairing** (**Pair** screen, asks first) forgets only the open desktop, and
  opens another one. The desktop is not told, and cannot remove a phone yet: it
  goes on leaving sealed messages in the old folder until the phone's certificate
  runs out, after 14 days at most. If you pair with it again later, it sends only
  what has changed since.

## Messages

A sealed message's plaintext is UTF-8 JSON with a `type`, as the desktop's
`phone_sync.rs` sends and reads it (`protocol/Envelope.kt` here):

| Direction | Payload |
|---|---|
| desktop → phone | `{"v":1,"type":"question","question":{…question.rs JSON…}}`, sent again whenever the question changes |
| desktop → phone | `{"v":1,"type":"conversation","conversation":{…conversation.rs JSON…}}`, sent again when an agent replies or reports |
| desktop → phone | `{"v":1,"type":"repos","repos":{…repo_status.rs JSON…},"drafts_on":false}`, the repository status, sent again when it changes (read-only: nothing goes back); `drafts_on` says whether the desktop sends this phone the drafts |
| desktop → phone | `{"v":1,"type":"drafts","drafts":{…phone_drafts.rs JSON…}}`, all the drafts, sent again when one changes or a request was handled |
| either way | `{"v":1,"type":"text","body":"…"}` |
| phone → desktop | `{"v":1,"type":"answer","question_id":"q3","status":"answered"\|"declined","choices":[…],"text":"…"}` |
| phone → desktop | `{"v":1,"type":"reply","body":"…","conversation_id":"t3"}` (the user asks further) |
| phone → desktop | `{"v":1,"type":"dismiss","conversation_id":"t3"}` |
| phone → desktop | `{"v":1,"type":"drafts-on"}` (asks for the drafts) |
| phone → desktop | `{"v":1,"type":"draft-save","body":"…","request":"…","kind":"question"\|"task","repo":"o/app","clone":"app","send":false}` (a new one: kept as a draft, or sent to the agents if `send`; `repo` is optional, `clone` only for a repository with several clones) |
| phone → desktop | `{"v":1,"type":"draft-save","body":"…","conversation_id":"t5","request":"…","rev":"…","kind":"task","send":false}` (changes a draft, and sends it if `send`) |
| phone → desktop | `{"v":1,"type":"draft-send","conversation_id":"t5","request":"…","rev":"…"}` |
| phone → desktop | `{"v":1,"type":"draft-delete","conversation_id":"t5","request":"…","rev":"…"}` |

The phone keeps one item per question id and conversation id, one
repository status and one list of drafts, the newest by `sent_at`. It parses the desktop's JSON as
serde writes it (snake_case fields, kebab-case enums) and ignores unknown
fields; an unknown enum value reads as null (or `unknown`). Anything that is
not such JSON is shown as text.

The repository status (`protocol/Repos.kt`) looks like this; times are Unix
seconds, and fields that are null, false or empty strings may be left out:

```json
{"at": 1800000000, "repos": [{
  "name": "o/app", "url": "https://github.com/o/app", "path": "/home/u/src/app",
  "fetched_at": 1799999990, "error": "…only when GitHub failed…",
  "default_branch": "master", "open_prs": 31,
  "prs": [{"number": 7, "title": "…", "author": "alice", "draft": false,
           "review": "approved|changes-requested|review-required",
           "checks": "success|failure|pending", "mergeable": "mergeable|conflicting|unknown",
           "branch": "fix-flaky", "updated_at": 1799990000}],
  "commits": [{"oid": "f728ddc01234", "title": "…", "author": "…", "at": 1799970000, "checks": "success"}],
  "local": {"branch": "master", "upstream": "origin/master", "ahead": 1, "behind": 2,
            "dirty": 3, "last_fetch": 1799900000, "error": "…"}}]}
```

At most 50 repositories, the 20 most recently updated open pull requests
and the last 5 default-branch commits of each, titles cut to 120
characters; when it would exceed 192 KiB the desktop lists fewer pull
requests per repository (`open_prs` still counts them all).

### The list

The home screen lists the open desktop's `Desktop.inbox`:

- **The desktop's version decides.** A question goes from the list when the
  desktop's version of it is `answered`, `declined` or `withdrawn`, a
  conversation when it is `dismissed`, wherever that was done. What you do on
  the phone finishes nothing by itself: the item and what you sent ("Answer to
  q3: …") stay and say "waiting for the desktop to confirm". When the desktop
  refuses it, the item stays as the desktop has it, with a note saying why.
- **What was sent** about a question or conversation goes with it. A reply goes
  as soon as the desktop's version of the conversation has it: when the user
  says the same there more often than before the reply. A reply sent by an app
  version that did not keep that count stays until the conversation is
  dismissed.
- **Notes** stay, both ways.
- **Nothing is deleted.** Finished items stay among the stored ones (the phone
  keeps the newest 500 of each desktop), so an older version that arrives late
  does not bring one back, a screen that shows one shows how it ended, and one
  that the desktop opens again is listed again.

### Drafts

`drafts` (`protocol/Drafts.kt`) looks like this; `to`, `context`, `cut`,
`attachments`, `more` and `refused` may be left out:

```json
{"list": [{"id": "t5", "rev": "0f1e…", "kind": "question|task", "title": "…", "to": "claude",
           "context": {"host": "github.com", "owner": "o", "name": "app", "path": "/home/u/src/app",
                       "pr": 42, "refs": [{"path": "src/net.rs", "start_line": 80, "line": 95}]},
           "text": "…", "cut": true, "attachments": ["/home/u/shot.png"], "saved_at": "2027-01-15T08:00:00Z"}],
 "more": 3, "done": [{"request": "aaaa…", "refused": "…why, if it was not done…"}]}
```

- **The list is the truth.** The phone never changes its copy. What you do is
  kept beside it as a request (`Desktop.draftOps`) and shown as not on the
  desktop yet, until a list says in `done` that it was handled. A refused one
  stays, with the reason and your text, until you go on from it or discard it.
- **Kept first, then sent.** A request is saved on the phone before it goes to
  the bucket, and each poll sends what could not be sent. "Send again" repeats
  the message with the same `request` id (32 hex digits the phone makes up);
  the desktop carries a request out once.
- **Versions.** `rev` identifies what a draft says. A change names the one it
  was made to, and the desktop does nothing if the draft says something else
  by now. The editor notices too: it shows the desktop's text and only
  replaces it when told to. One change to a draft at a time: the next one
  waits for the version that comes back.
- **Limits.** At most 64 KiB of UTF-8 a text. The desktop cuts longer ones
  (`cut`: they cannot be changed here) and leaves out the oldest drafts beyond
  512 KiB (`more`).
- **Older versions.** An app from before drafts would show the list as a note
  in raw JSON, and a draft sent as a conversation would look like open work.
  So a desktop only offers the drafts, with `"drafts_on":false` beside the
  repository status, which older apps ignore; it sends them, as their own
  message type, once the app asks with `drafts-on`. An older desktop would
  answer messages about drafts with a "not done" note: without the offer the
  app sends none, and says that the desktop needs a newer version.

## What the desktop does

The desktop (ghvisualize 0.2.0 and later, `phone_sync.rs`) syncs with each
paired phone every 20 seconds while its window runs, and once on
`ghvisualize-agent phone-sync`. Each sync:

1. publishes its receiving-key certificate when the key rotates (weekly),
   and daily anyway;
2. takes the phone's messages and applies them: `answer`, `reply`,
   `dismiss`, `text` notes, which become new questions for the agents, and
   the `draft-…` requests. What cannot be applied comes back to the phone as a note saying why;
3. sends every open question and conversation that changed, and the final
   state of those the phone has once they close;
4. sends the repository status when it changed, and at most hourly when only
   its time did. The window makes it with each refresh (one light GraphQL
   query per repository, only while a phone is paired, plus `git` in the
   clone) and saves it as `instance/repo-status.json`;
   `ghvisualize-agent phone-sync` sends that file as it is;
5. sends the drafts when they changed, to a phone that asked for them. Agents
   never see a draft, also not one written on a phone, until you send it.

What it does not do yet: remove a paired phone (from `peers.json` and its
folder in the bucket). The phone's actions on the repository status are
read-only: it opens GitHub links in the browser, nothing more.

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
presigned URLs identical to rusty-s3's, and the repository status message
(`repos_message`, the same as `ReposTest`'s `REPOS_VECTOR`). Without the
file, the test is skipped; vectors made before the repository status skip
that part.

`ReposTest` parses `REPOS_VECTOR`, the desktop's repository status message
byte for byte: the desktop's `phone_sync.rs` test asserts that its
`repos_message()` writes exactly that string. `DraftsTest` does the same for
the drafts (`DRAFTS_VECTOR`, the desktop's `drafts_message()`) and for the
phone's messages about them, which the desktop's tests parse.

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

`phone-…` steps are about the desktop whose code is in the work folder. For two
desktops on one phone, use one `STORE` and a `WORK` for each, whose
`phone-state.json` are links to the same file; `desktop-ask` (below) gives both
the ids q1 and t1, and `phone-answer` answers them.

The same with the desktop's own phone sync, for the repository status
(`D` runs a step of the desktop's `phone_sync::tests::interop_step`, `P` one
of `InteropStepTest`):

```sh
export GHV_INTEROP_STORE=/tmp/ghv-store GHV_INTEROP_WORK=/tmp/ghv-work
D() { (cd ../../RustroverProjects/ghvisualize && GHV_INTEROP_STEP=$1 cargo test --lib phone_sync::tests::interop_step -- --ignored --nocapture); }
P() { GHV_INTEROP_STEP=$1 ./gradlew :shared:jvmTest --tests '*InteropStepTest*' --rerun; }
D desktop-offer; P phone-pair; D desktop-accept
D desktop-repos; D desktop-sync     # sends "repos"
P phone-repos                       # receives it and checks it against REPOS_VECTOR
D desktop-sync                      # nothing new: sends nothing
```

And for the drafts, in new folders after `D desktop-accept`; the phone's step
asks for them, changes one and writes one, sends one and deletes one, then
finds none left:

```sh
D desktop-repos; D desktop-draft
for i in 1 2 3 4; do D desktop-sync; P phone-drafts; done
D desktop-show                      # the task t1 is open, with the text from the phone
```

## Known differences and limits

- Ed25519 verification is BouncyCastle's. ed25519-dalek's `verify_strict`
  also refuses small-order R and A points. Honest signatures verify the same
  on both sides.
- Release builds are not minified yet (BouncyCastle keep rules not worked out).
- Markdown in question bodies is shown as plain text.
- The repository status lists only the 20 most recently updated open pull
  requests of each repository, so the Failing view can miss an older one
  that fails. It is as current as the desktop's last refresh.
- App versions before the repository status show its messages as notes
  (raw JSON): update the app on every paired phone.
- Attaching files to a draft, or changing what it is about, is only possible
  on the desktop.

## License

Copyright (C) 2026 Jan-Espen Oversand <sigsegv@radiotube.org>

This program is free software: you can redistribute it and/or modify it under
the terms of the GNU General Public License as published by the Free Software
Foundation, either version 3 of the License, or (at your option) any later
version. See [LICENSE](LICENSE) for the full text.

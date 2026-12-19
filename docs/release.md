# Custom Plugin Repository Release Contract

Entry point: `python3 scripts/release.py prepare|publish --receipt <prepare.json in an external task directory>`. It depends only on the Python 3.9+ standard library; the build still uses this repository's Gradle, IDEA 2026.2 and JBR 25, see the [platform contract](platform-2026.2-notes.md). Only the maintainer or a coordinator explicitly authorized by the user to push/release may run `publish`; preparation, fixtures or a passing build do not grant release permission. The script does not install the plugin or change IDEA settings; Marketplace updates use a separate explicit entry point.

A Chinese translation of this document is kept in [docs/release_zh.md](release_zh.md).

## Identity and version

- Plugin id: `io.github.jieyuexing.cvs`; name: `OpenCVS`.
- The version comes from `gradle.properties`; the tag is the same as the version; the ZIP is `build/distributions/intellij-cvs-plugin-<version>.zip`.
- The current install range is `232` through `263.*`; do not change the compatibility range just to pass validation.
- Version/tag must be a stable dotted numeric version with no leading zeros, for example `262.0.1`. Compare segment by segment, treat missing segments as zero, following the subset of IntelliJ `VersionComparatorUtil` used here; `262.0.0` and `262.0` are equivalent. A non-numeric tag is not silently ignored; stop and ask the maintainer to check it.
- The only `META-INF/plugin.xml` inside the ZIP (in a `lib/*.jar`) must have an id, name, version and since/until range matching this repository's identity and properties.
- The update index is fixed to `https://raw.githubusercontent.com/jieyuexing/intellij-cvs-plugin/main/updatePlugins.xml`; downloads are fixed to `https://github.com/jieyuexing/intellij-cvs-plugin/releases/download/<version>/intellij-cvs-plugin-<version>.zip`.

## Preparation and commit

First commit the source, version, scripts and bilingual documentation as the version commit; keep the old `updatePlugins.xml`. When initially establishing the channel, the version commit must not contain the new XML. `prepare` requires main and the working tree to be completely clean, local `origin/main` to match live remote main and be an ancestor of HEAD (equal or locally ahead is allowed; behind and diverged are rejected); all local and remote tags must be lower than the new version, and the new tag must not exist. It only reads the remote; it does not fetch or push.

```bash
# Run from the repository root. The task directory is created in advance by the
# coordinator; do not use the system /tmp.
export TMPDIR="/absolute/path/to/task-directory"
export TMP="$TMPDIR"
export TEMP="$TMPDIR"
export JAVA_HOME="$HOME/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home"
python3 -B scripts/test_release.py
python3 -B scripts/release.py prepare --receipt "$TMPDIR/prepare.json"
```

`prepare` runs `check_i18n_keys.py`, `check_rust_roadmap.py`, `./gradlew compileJava` and `./gradlew buildPlugin` in order. A build failure stops the process; do not change the build configuration to bypass a missing environment. It then verifies the ZIP, re-confirms that local and remote state have not changed, generates the root XML, and writes a receipt in the specified task directory containing the commit, remote baseline, properties and SHA-256 hashes of the ZIP/XML. The receipt file must never be overwritten; after a failure, keep the scene and prepare again under a new name.

After preparation succeeds, commit only `updatePlugins.xml` as one direct normal commit on top of the version commit (no merge commit):

```bash
git add -- updatePlugins.xml
git commit -m "Publish online update index"
```

Do not push this XML commit with an ordinary `git push` before the asset has been released. Keep the prepare receipt and the original ZIP; any later source change or rebuilt artifact requires preparing again. The receipt is a local verification record, not a signature or an authorization token.

## Release order

After explicit user authorization, the coordinator runs the following on the same clean main and the original ZIP:

```bash
python3 -B scripts/release.py publish --receipt "$TMPDIR/prepare.json"
```

1. Check the receipt, the version commit, the unique direct XML commit and its file scope, and the ZIP/XML hashes; live remote main must still be the prepare baseline, the new tag must still not exist; local `origin/main` must still match live remote and be an ancestor of the version commit, so both the version and XML commits can be fast-forward pushed. Require the origin read and push URLs to be unique and equal to `git@github.com:jieyuexing/intellij-cvs-plugin.git`.
2. Atomically push the version commit to main and a same-version tag; do not push the XML, do not create a local tag, do not force push.
3. Create the release and upload the asset with `gh release create <version> <zip> --repo jieyuexing/intellij-cvs-plugin --verify-tag`.
4. Issue a HEAD request to the public ZIP URL, then GET it and verify the complete SHA-256.
5. Recheck local and remote main, then push the XML commit.
6. Fetch the fixed raw URL and compare it byte-for-byte with the generated XML; do not automatically retry for cache delay. If it is not yet consistent or the read fails, explicitly report that all earlier remote operations succeeded and exit with status 0, but mark raw verification as pending manual completion and print a read-only recheck command.

Therefore, before IDEA can read the new XML, the asset is already publicly downloadable and byte-identical. During that window IDEA may temporarily show only the old version; a dangling download URL must never be exposed first. External maintainers must also avoid concurrent releases and deleting/replacing published assets.

## Failure and manual recovery

Except for the final raw XML manual recheck prompt, any failure exits immediately with a non-zero status and shows the completed steps plus the failed/indeterminate steps; it does not retry automatically and does not roll back remote state. An exception or interruption may happen after the server has succeeded but before the client has received a receipt, so do not judge remote state by exit code alone. Keep the terminal output and the prepare receipt. Do not simply rerun `publish`: an existing tag or a changed main will be rejected.

1. **Validation or first push fails:** read-only check with `git ls-remote origin refs/heads/main refs/tags/<version>` to confirm the actual main/tag SHAs. If there are no remote side effects, fix the local cause and prepare again; if the tag already exists, handle it manually as in the next item.
2. **Tag exists but release fails:** use `gh release view <version> --repo jieyuexing/intellij-cvs-plugin` to check whether the release exists and whether the asset is complete. Only create it manually after confirming it does not exist; a missing asset may be uploaded after confirming the same tag/commit, but never overwrite an asset with the same name and different bytes. Stop on conflict; do not delete the tag or overwrite assets.
3. **Asset exists but HEAD/GET or XML push fails:** first confirm the tag points at the receipt version commit, download the ZIP and verify the SHA-256, and check remote main. If remote main is still the version commit and local HEAD is still the verified XML commit, push only that exact XML commit SHA with explicit authorization: `git push origin <xml-commit>:refs/heads/main`. If remote main has changed, coordinate manually; do not rebase or force push.
4. **XML pushed but raw check fails:** read-only check main and the fixed raw URL; allow the coordinator to wait for CDN cache refresh and recheck manually. The script returns 0 and clearly states that remote operations succeeded and raw verification is pending; it does not mean raw verification passed. Use the `curl … | python3 …` command printed by the script to compare with the local XML; only a recheck exit code of 0 means the bytes match. Do not rebuild the release, re-upload assets or roll back just because of cache delay.

Offline tests only prove checksum and ordering controls; actual GitHub release, CDN, and update discovery/installation in IDEA 2023.2/2026.2 must be accepted separately.

References: [JetBrains custom plugin repository format](https://plugins.jetbrains.com/docs/intellij/custom-plugin-repository.html), [IntelliJ version comparison implementation](https://github.com/JetBrains/intellij-community/blob/master/platform/util-rt/src/com/intellij/util/text/VersionComparatorUtil.java).

## 262.0.2: signing and Marketplace

The display name is **OpenCVS**, with no affiliation to the OpenBSD OpenCVS project or JetBrains. The name is the same as the OpenBSD project, so Marketplace guideline 1.2a/1.2c review may require a rename; the disclaimer does not guarantee approval. The plugin id and vendor remain unchanged.

### Initialization and custody

After authorization to initialize, run `python3 -B scripts/setup_signing.py` from the repository root with a `TMPDIR` set to mode 0700. The script refuses an existing private key, certificate or any of the three historical signing entries; it never overwrites or rotates automatically. It generates an RSA 4096 private key encrypted with AES-256-CBC in PKCS#8 format and a self-signed SHA-256 certificate valid for 3650 days.

- Private key: `~/Library/Application Support/intellij-cvs-plugin/signing/private-key.pem`; directory 0700, file 0600, owned by the maintainer, no symlink in the path.
- Password: login keychain item `intellij-cvs-plugin-signing-password`, generated randomly and read back for verification; not stored in the repository, argv or logs.
- Public certificate: [signing-cert.pem](signing-cert.pem), safe to commit. The certificate is not secret.

Back up the private key and password separately in encrypted form, and verify recovery offline. Do not store the password next to the private key; a backup of only the private key cannot be restored once the password is lost. Rotation requires explicit maintainer authorization: keep the old key and certificate for validating historical versions, move the old material to protected backup, remove the original entries, re-initialize and commit the new certificate, and contact Marketplace support about the requirements for changing signing identity. If the key or password is irrecoverably lost, generate a new identity and coordinate trust updates; if it is leaked, stop publishing immediately and contact Marketplace support. A failure mid-script cleans up files created in that run; after a keychain refusal/timeout it stops accessing the keychain, clearly reports that an entry may remain, and leaves it to the maintainer. Deleting a file does not claim physical erasure on APFS/SSD.

Gradle `signing` uses `privateKeyFile`, `certificateChainFile` and the environment variable `OPENCVS_SIGNING_PASSWORD`. Version 2.18.1 passes the password to Java argv by default, so this repository replaces the `signPlugin` action: `scripts/SigningBridge.java` reads the environment variable in a child JVM and invokes the official ZIP signer in memory. Do not enable Gradle debug, build scans or configuration cache that could record the secret; the release entry point disables persistent daemon/configuration cache and suppresses or redacts secret output.

`prepare` first checks private-key permissions, the certificate and the keychain password, then runs the existing checks/build, `signPlugin` and `verifyPluginSignature`. Any missing item or signature verification failure stops the process and no XML/receipt is generated. The final signed ZIP is copied to the original channel path `build/distributions/intellij-cvs-plugin-<version>.zip`; `-signed.zip` is a byte-identical intermediate artifact, and the release entry point locks the former. The schema 2 receipt records the final signed ZIP hash; a schema 1 receipt cannot be published. GitHub `publish` also verifies the signature again.

### First web upload (performed by the user)

1. Log in to the JetBrains Marketplace account, confirm the maintainer profile, available vendor URL and email `jieyuexing@outlook.com`, and read/accept the Developer Agreement.
2. Fill in trader/non-trader status and the required contact details as applicable.
3. Create the plugin page, upload the **262.0.2 signed ZIP** locked by the prepare receipt, and verify id `io.github.jieyuexing.cvs`, name OpenCVS, version, 232–262.* install range and icons.
4. Set the source code URL to `https://github.com/jieyuexing/intellij-cvs-plugin`, the Apache-2.0 license/EULA (repository LICENSE), and keep the upstream copyright and unofficial/no-affiliation notices.
5. Check the English description, change notes and contact details. Every upload has a Verifier and human review; internal APIs, compatibility issues and name conflicts may block it. Neither review duration nor approval is guaranteed.
6. Save the page URL and review result; only after the first web upload is complete may the later automated update entry point be used. This round does not perform the upload or installation.

### Marketplace field record

- Plugin page: <https://plugins.jetbrains.com/plugin/34911-opencvs> (numeric id `34911`, xmlId `io.github.jieyuexing.cvs`). Review status can be checked read-only at `https://plugins.jetbrains.com/api/plugins/34911` and `/api/plugins/34911/updates` (unapproved versions are not listed publicly).
- 2026-10-09: user first web-uploaded `262.0.3` (update id `1190253`, `approve=false`). The same-day review reply (ticket #9241280) said Plugin Verifier reported Internal API usage and asked for removal and re-upload; it raised no objection to the name. Local `verifyPlugin` reported 32 issues for IU-262 (`CharsetToolkit`, `ActionsBundle`/`IdeBundle`, `SLRUCache`, `FileChooserFactoryImpl`, `ChangesUtil`, `AbstractVcs.filterUniqueRoots`/`getCustomConvertor` overrides), and 0 for IU-232.
- At upload time the Source code URL field was empty; it needs to be set to `https://github.com/jieyuexing/intellij-cvs-plugin` in the page settings (guideline 3.3).
- 2026-10-09: user uploaded `262.0.4` (update `1190288`, ticket #9241812); it was rejected automatically after 3 minutes, again for Internal API (the remaining two `AbstractVcs` overrides). A reply was drafted asking for public API guidance or an exception.
- Marketplace verification results for `262.0.4` (update `1190288`, Verifier 1.410): IU-232/233/241/242/243/251/252 all had WARNINGS (0 internal API, non-blocking); IU-253.33813.55 and IU-261.27258.48 had PROBLEMS with 3 issues each; IU-262.10968.63 had PROBLEMS with 2 issues. All remaining issues were `CvsVcs2` overrides of `AbstractVcs`: `getCustomConvertor()`, `filterUniqueRoots(List, Function)`; 253/261 also added `isVersionedDirectory(VirtualFile)`, which is no longer marked Internal in 262. The IDE smoke run (IDE_PERFORMANCE, IU-262.10968.63) was OK.
- 2026-10-09: `262.0.5` was first released to the GitHub channel; the user quickly tried it in the local IDEA on two large local CVS working copies (mapping expansion, Changes list, diff) and reported normal behavior. The coordinator then ran `release.py marketplace` to upload it (update `1190327`). Local Plugin Verifier reported 0 internal API usages and 0 compatibility problems on IU-232/243/253/261/262; Marketplace results are checked by the method below.
- 2026-10-10: `262.0.6` (no longer hangs forever after read timeout; default timeout 300 seconds) was prepared, published and uploaded to Marketplace by the coordinator in order: GitHub Release and raw XML matched; Marketplace upload was update `1191080`, submitted with `approve=false` and awaiting review. No local IDEA smoke was done.
- 2026-10-11: `262.0.6` was approved and listed. Before `262.0.7` (content hash cache, batching plain updates by upload size) was released, the local build was smoke-tested in the maintainer's IDEA 2026.2: a whole local large document directory updated in 16 batches, timestamp-drift files went from 2068 to 25 (the rest had genuinely different content). The coordinator then ran `prepare`, `publish` and `marketplace`: GitHub Release and raw XML matched; Marketplace upload was update `1191344`, `approve=false`, awaiting review. `test_release.py` requires the task directory to be mode 0700, otherwise signing tests fail.
- 2026-10-12: `262.0.8` (`CvsRootChecker.isRoot` no longer treats owned subdirectories as roots; collapses redundant child mappings during scans into mapping history) fixed 800 and 127 accumulated child mappings in two local working copies since 262.0.5. Per the user's instruction there was no local IDEA smoke; the coordinator ran `prepare`, `publish` and `marketplace`: GitHub Release and raw XML matched; Marketplace upload was update `1191906`, `approve=false`, awaiting review. Real-IDE acceptance of the polluted projects remained to be done after installing locally.
- 2026-11-24: `262.0.9` (`FileReadOnlyHandler` uses `NioFiles.setReadOnly` again, fixing updates that aborted when deleting/overwriting a local read-only file on 2026.2, issue #1). Before release, `readonly_handler_test` passed on Windows CI (`.github/workflows/windows-tests.yml`); no local IDEA smoke. The first `prepare` failed because the `git ls-remote` connection was dropped; re-preparing under a new receipt name succeeded. `publish` pushed the version commit and tag, then `gh release create` hit HTTP 408 while uploading the zip and gh deleted the draft. Following steps 2–3 of “Failure and manual recovery”, the release was confirmed absent, then manually created with the asset uploaded, SHA-256 verified against the receipt, and the XML commit pushed by exact SHA; raw XML matched byte-for-byte after about 7 minutes (CDN `max-age=300`). After user authorization, `release.py marketplace` uploaded it (update `1227693`, `approve=false`, awaiting review): `marketplace` requires HEAD to be the XML commit, while the release-record commit had been pushed after it, so `git reset --keep <XML commit>` was used temporarily for upload, followed by `git merge --ff-only origin/main`. The entry point needs `JAVA_HOME` pointing to JBR 25; under JDK 8 `verifyPluginSignature` reported that Gradle requires JVM 17.
- 2026-12-03: `262.0.10` (the update progress handler no longer counts a twice-scanned file twice and keeps the progress passed to the IDE within [0, 1], fixing `IllegalArgumentException` on IDEA 2026.2, issue #2). Before release, `progress_overshoot_test` passed locally and on Windows CI; CI overall was still red because of the pre-existing failures `change_scope_test`, `root_discovery_lifecycle_test` and `root_mappings_test`; no local IDEA smoke. `prepare` and `publish` each passed once; the GitHub Release zip SHA-256 and raw XML matched. After user authorization, `release.py marketplace` uploaded it the same day (`publishPlugin` succeeded, awaiting review; the public API does not list unapproved versions, so the update id was not obtained): it again needed a temporary `git reset --keep <XML commit>`, followed by `git merge --ff-only origin/main`.
- 2026-12-03: `262.0.11` (install range extended to 263.*; `com.intellij.platform.vcs` made optional for 2026.3; fixed the inverted null check in `getMergeProvider()` that prevented conflicted files from opening the merge dialog; description and change notes English only). Built against the 2026.2.1 baseline (including `instrumentCode`, 23 `.form` classes instrumented, Java 17 bytecode). Before release: Plugin Verifier 1.411 reported 0 compatibility problems on 2026.2.1 and the local 2026.3.1 RC; in an isolated 2026.2.1 sandbox the plugin loaded, the optional dependency was excluded as required, and configuration/merge dialogs opened; PR #3 Linux (2026.2.1, 2026.3) and Windows CI were green. The first two `prepare` runs failed due to intermittent SSH `ls-remote` disconnects through the local proxy, the third passed; `publish` pushed the version commit and tag, created the release, then stopped on a TLS disconnect while checking the public asset. Following step 3 of “Failure and manual recovery”, main/tag were read-only confirmed at the version commit, the downloaded zip SHA-256 matched the receipt, and the XML commit was pushed by exact SHA; the raw XML matched byte-for-byte on the second read. `release.py marketplace` then uploaded successfully (`publishPlugin` succeeded; on 2026-12-07 the public `/api/plugins/34911/updates` confirmed `262.0.10` and `262.0.11` were both `approve=true` and listed).
- 2026-12-07: `262.0.12` (merged `1d7b720`, `6a3f2c8`, `a18caf8`, `f08baa4`, four large-repository synchronization and empty-directory pruning improvements; no IntelliJ Platform API calls changed; version commit `ebdaf32`, XML commit `33bac7b`). Before release, local JBR 25 passed `check_i18n_keys.py`, `check_rust_roadmap.py`, `test_release.py`, `sync_quick_wins_test.py` (10/10), `upload_batch_command_test.py`, `upload_batch_planner_test.py`, `plugin_dependencies_test.py`, `progress_overshoot_test.py` and `buildPlugin` (2026.2.1 baseline); no before/after timings were measured in a real large CVS repository, and Plugin Verifier was not rerun locally (left to GitHub CI and Marketplace Verifier). `prepare` passed once (signed ZIP SHA-256 `31fba046ef599b857ed4a077f070f13bec6a69010f514b7323b81523b1c0901d`); `publish` pushed the version commit and tag, then stopped at `gh release create` on `api.github.com/graphql: EOF`. Following steps 2–3 of “Failure and manual recovery”, `release not found` was confirmed read-only, the release was manually created with the original signed ZIP, the downloaded SHA-256 matched, and the XML commit was pushed by exact SHA; raw XML matched byte-for-byte on the first read. `release.py marketplace --first-upload-completed` then uploaded successfully from the XML commit (`publishPlugin` succeeded, awaiting review), and the GitHub repository description was corrected to `2023.2–2026.3`.
- 2026-12-19 (prepared locally, not released): `262.0.13` — file history now reports revisions incrementally while the CVS log is parsed, the log query runs quietly/non-modally without blocking VFS refreshes, revision/branch metadata and symbolic-name lookups are cached/indexed, and CVS actions declare `ActionUpdateThread.BGT` so newer IntelliJ builds no longer throw “VCS_VIRTUAL_FILES is requested on EDT” during `MergeAction` presentation. CVS repository “Browse Changes” now opens a plugin-owned table with visible, resizable column headers instead of the platform commit tree, which has no column model. The user built the plugin locally and reported that file history works and seems somewhat faster. No version commit, tag, signed ZIP, release, update XML, receipt or Marketplace upload has been created for this version.
- Query method (the `jetbrains-marketplace-token` is in the keychain; pass the token to curl through a pipe, not in argv): `GET https://plugins.jetbrains.com/api/verifications/update/<updateId>?verificationType=INTELLIJ_COMPATIBILITY&verificationType=IDE_PERFORMANCE` with header `Authorization: Bearer <token>`; it returns `resultType` and `verificationVerdict` per IDE. The full report's `fullVerificationResultUrl` redirects with 301 to `https://downloads.marketplace.jetbrains.com/files/<pluginId>/<updateId>/verification/<ideVersion>/<verifier>/verifier.json`, which needs no authentication.
- Marketplace Compatibility verification for `262.0.3` (Verifier 1.410, IntelliJ IDEA only): the IDE smoke run on 2026.2.3 was Success; static checks reported 32 internal API usages on 2026.2.3, 24 on 2026.1.5, 24 on 2025.3.6.1, 20 on 2025.2.6.3/2025.1.7.2/2024.3.7.1, 6 on 2024.2.6, 4 on 2024.1.7/2023.3.8 and 0 on 2023.2.8 (warnings only). Every version had one compatibility warning about historical package names and no compatibility problem. A Problems status was caused only by internal API; scheduled-for-removal and deprecated usages counted as warnings only.
- Commit `5a7ad5e` on 2026-10-09: `ActionsBundle`/`IdeBundle` were replaced with plugin-owned English/Chinese keys, guarded by `check_i18n_keys.py`; IU-262 internal API went from 32 to 23, IU-232 remained 0. The remaining 23 (`CharsetToolkit` 14, `SLRUCache` 4, `FileChooserFactoryImpl` 2, `AbstractVcs` overrides 2, `ChangesUtil` 1) were cleared before releasing `262.0.4` and uploading to Marketplace.

### Outstanding items for 2026.3 support

- Plugin Verifier has not been run against the final 2026.3 (263.7307.*), and the plugin has not been installed there; earlier 2026.3-side checks and sandbox verification used the local 2026.3.1 RC (263.8311.100). CI only builds and runs offline tests against the final 2026.3.
- Windows real-install smoke has not been done; it will be done as needed after the maintainer installs IDEA on the Windows machine.

Marketplace screenshots: the maintainer has uploaded 6 images to the plugin page (project tree and local changes, file history, annotate, compare with repository version, configure CVS root, CVS menu), all from a self-made example repository with no real project information.

### Subsequent Marketplace updates (separate authorization)

The user enters the token personally to avoid putting it on the shell command line or in history; the `-w` value is omitted below so macOS prompts for it (first confirm the default keychain is the login keychain):

```bash
security add-generic-password -a intellij-cvs-plugin -s jetbrains-marketplace-token -w
python3 -B scripts/release.py marketplace --first-upload-completed --receipt "$TMPDIR/prepare.json"
```

The token can first be written in Keychain Access; do not use a `-w <token>` command containing the real token. The entry point checks clean main, the version/XML commit relationship, receipt/ZIP/XML hashes and signature, then reads `jetbrains-marketplace-token` from the login keychain and injects it only into the `publishPlugin` child process. The Gradle upload task does not rebuild or re-sign, and checks the ZIP SHA-256 again; a missing token fails clearly. An upload failure is not retried automatically; check server state on the web page first. `--first-upload-completed` is an explicit operator declaration about an existing web upload; it does not upload the first version for you.

Both channels use the same id, version and signed ZIP. It is recommended to release through the GitHub asset → update XML contract first, then submit the same version to Marketplace; the two channels may be temporarily out of sync during review, and the same-version asset must not be modified repeatedly to bypass review. A self-signed certificate does not automatically become an IDE trust root in the custom repository, so users may still need to inspect and trust the public certificate; successful signature verification does not prove installation/runtime acceptance.

### Local verification entry points

```bash
python3 -B scripts/test_release.py
./gradlew --no-daemon --console=plain verifyPlugin
# When replacing the downloadable 2026.3 upper bound with a locally installed IDE:
./gradlew --no-daemon --console=plain verifyPlugin -PverifyLocalIde="$HOME/Applications/IntelliJ IDEA.app"
```

Verifier checks `IU-2026.3` by default (`-PverifyLocalIde=<IDE dir>` switches to the specified local IDE), `IU-2023.2.8`, and intermediate versions `IU-2024.3.6`, `IU-2025.3.6.1` (override with `-Pverifier253Path`) and `IU-2026.1.5` (override with `-Pverifier261Path`); add `-PverifyCrossProduct=true` to also investigate WebStorm 2026.2. The offline `verifier-cli` can also check already cached targets directly without triggering downloads of uncached targets. When targets are cached, add `--offline` to avoid remote metadata TLS failures; still distinguish unresolved dependencies from a completed scan. Do not delete targets to bypass errors. The report must distinguish compatibility problems, internal API, deprecated/experimental usages and environment errors. Detailed results are held by the execution record for the round.

Sources: [plugin signing](https://plugins.jetbrains.com/docs/intellij/plugin-signing.html), [publishing plugins](https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html), [Marketplace approval guidelines](https://plugins.jetbrains.com/docs/marketplace/approval-guidelines.html).

## 2026-10-09: expanded compatibility investigation

The original descriptor had 0 compatibility problems on IU-232.10335.12, IU-243.26574.91, IU-262.10968.63 and WS-262.8665.259; internal API counts were 0, 20, 23 and 23 respectively, plus one historical package-name warning on each target. The first online run failed because of a remote metadata TLS handshake failure; after caching targets, `verifyPlugin --offline -PverifyCrossProduct=true` completed the scan, with exit 1 caused by internal API.

This did not reproduce the compatibility problems claimed on the Marketplace page, nor did it prove that all declared products are compatible. Therefore no IDEA/Java dependency is added without a behavioral need, and the install product range is not narrowed; we wait for concrete IDE builds and issue entries from the page before reproducing precisely. The original reports are held by that round's task RECORD.

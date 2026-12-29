# eldeeb (الديب) — recovered copy

History for this repository came from `eldeeb-git-history.tar.gz`, handed over on 2026-12-28
(sha256 4429bf678c8e1f0644d06a79e7cf8035af7d22d5665a23786263ea3a26d3ba4c): one root commit
674bb7e "ElDeeb 0.18.6 source" containing the whole 0.18.6 tree.

The GitHub account that held the original repository was suspended, so the project's earlier
history, if it existed there, is gone. What is here is the complete 0.18.6 source tree and its
single recovered commit, plus this note.

Where the code was rebuilt from: the build agent's workspace, which is why the commit exists at all.

## Which commit is the real 0.18.7

The app source for 0.18.7 (versionCode 70, versionName "0.18.7") is commit **5f46d93**,
"eldeeb: CircleCI release config, 0.18.7 (versionCode 70), from the handover of 2026-12-28".

Every commit after 5f46d93 changes `.circleci/config.yml` only. No app code, no resources, no
manifest, no signing config. `git diff --stat 5f46d93 HEAD` prints that one file, so any later
commit carries the same app as 5f46d93 and differs only in how CI builds it.

The tag `v0.18.7` points at 82b9328, the first CI-config fix on top of 5f46d93. Same app tree.

The release APK that was built and handed over came from c742a84 (tag `v0.18.17`), which is
5f46d93 plus CI-config commits. Its sha256 is
a5f1e814fb890315133168336cf7f3a9f40f62ed51168b60f358a220c1f0277f and it is 44,746,097 bytes.
The APK records its own source revision in `META-INF/version-control-info.textproto`
(c742a84f2b8c1504e05d9943f3a9329dc4609e4a), so the artifact can be traced back without this file.

## Getting a binary artifact out of CircleCI without a session

CircleCI's artifact links need a signed-in session, and a session is not something a script can
hold. This is the route that works, and it cost a whole night to find:

1. The artifact URL on `output.circle-artifacts.com` answers 307 to
   `app.circleci.com/private/...`. Without the session cookie that path returns
   `{"message":"not found"}`. With the cookie it redirects again to a presigned S3 URL, and a
   browser `fetch` cannot read across that redirect, so the bytes are not reachable from script
   inside the page either.
2. A `text/plain` artifact is different: it renders in the tab. The tab's final URL is the
   presigned S3 link (`circleci-tasks-prod.s3.us-east-1.amazonaws.com/...&X-Amz-Signature=...`),
   and that link needs no cookie at all.
3. So the CI config writes a base64 copy of the APK next to the binary one
   (`artifacts/app-release.apk.b64.txt`), the tab is opened on that artifact, the signed URL is
   read out of the tab, and the file is fetched directly with curl. `X-Amz-Expires=60`, so fetch
   it at once, then `base64 -d` it back into an APK.

Checking the result, without an Android SDK on hand:
- `unzip -t` for zip integrity, and `META-INF/version-control-info.textproto` for the commit the
  APK was built from.
- the strings: unzip `resources.arsc` and byte-search the exact sentences in UTF-8; the pool is
  UTF-8, so a typo or a stray space turns the search False.
- a compiled Kotlin default: parse `classes*.dex`, find the class, and read the `const/4` that
  seeds the field in the synthetic constructor. For `SpeedSettings.maxConcurrent` the instruction
  was `const/4 v3, 5` in 0.18.7 and `const/4 v3, 3` in 0.18.8. `androguard` does this in a few
  lines (`pip install androguard`, then `DEX(zip.read("classes2.dex"))`).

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

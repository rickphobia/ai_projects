# APKs reach the tablet through GitHub Releases, each app signed with its own key

CI builds the APK. Merging to `main` publishes a prerelease (`ricknotes-v<N>`), which Obtainium on the tablet passes over until the owner presses a button on GitHub; then it installs as "RickNotes". Every green PR publishes a prerelease (`ricknotes-pr-<N>`) that installs as a separate app, "RickNotes Preview" (`com.rickphobia.ricknotes.preview`), pointed at a copy of the Study folder, so an unmerged build can never touch the real notes or replace the working app. The tablet lives at the dorm, away from the home server, so a build has to be installable from GitHub with nothing else running. Every RickNotes APK is signed with one release key, stored outside the repo and as a GitHub secret, because Android only installs an update signed with the same key and the alternative, uninstalling, wipes the API keys and settings.

RickNotes Preview is signed with a throwaway key that signs nothing else. A pull request's build runs the code the pull request holds, so it must never be given the key that proves an update to RickNotes is genuine.

The button also goes back to an older version. Android installs only a higher number, so CI builds the old commit
again under a new one. It is the same workflow as every other build, because its run number is the version: a second
workflow would have a counter of its own, and two builds could get one number.

The release key sits in a GitHub environment that only `main` may use, in a job that signs only commits of `main`.

**Trade-offs:** the repo is public, so the APKs are public downloads (they contain no secrets). Losing the signing key means one uninstall and re-entering settings, so the key needs a backup. The preview key has none: losing it means one uninstall of the Preview.

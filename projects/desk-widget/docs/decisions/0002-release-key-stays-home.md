# The release APK is signed at home, not in GitHub Actions

The app can stop chats, change usage limits and spend a saved refill. Whoever holds its signing key can make an update that Android installs over it. So the key never goes to GitHub: CI builds and tests a debug app only.

A release APK may be built on any machine, with a throwaway key; `scripts/release.sh` then signs it again on the owner's own machine, with the owner's key, and verifies it. The password comes from a file that only `apksigner` reads. The price: a release is a command, not a merge, and the owner trusts the machine that built the APK, since signing doesn't check what is inside it.

# The release APK is signed at home, not in GitHub Actions

The app can stop chats, change usage limits and spend a saved refill. Whoever holds its signing key can make an update that Android installs over it. So the key never goes to GitHub: CI builds and tests a debug app only, and `scripts/release.sh` signs on the owner's own machine. The price: a release is a command, not a merge.

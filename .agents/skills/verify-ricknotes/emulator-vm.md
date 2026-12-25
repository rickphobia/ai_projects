# Run the RickNotes emulator on a Cloud VM

Use one dedicated Linux x86-64 Compute Engine VM with nested virtualization enabled, four or more vCPUs, at least 8 GB RAM and space for an Android SDK and AVD. Keep the emulator ports private. The home server needs SSH access only.

## VM setup

1. Install Java 17, `unzip`, the [Android command-line tools](https://developer.android.com/studio#command-line-tools-only) under `$HOME/Android/Sdk/cmdline-tools/latest`, and the Linux libraries needed by the headless emulator. Give the SSH user access to `/dev/kvm` (the `kvm` group). Log in again after changing groups. On Ubuntu 24.04:

   ```bash
   sudo apt-get update
   sudo apt-get install -y openjdk-17-jre-headless unzip libpulse0 libgl1 libnss3 libxcomposite1 \
     libxcursor1 libxi6 libxtst6 libasound2t64 libx11-xcb1 libxkbfile1
   sudo usermod -aG kvm "$USER"
   ```

2. Run the following as that user. Accept the SDK licenses and decline a custom hardware profile. Check that acceleration works before proceeding.

   ```bash
   export ANDROID_HOME="$HOME/Android/Sdk"
   export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
   image='system-images;android-36;google_apis_tablet;x86_64'
   sdkmanager "platform-tools" "emulator" "$image"
   avdmanager create avd -n ricknotes-tablet -k "$image" -d pixel_tablet
   "$ANDROID_HOME/emulator/emulator" -accel-check
   ```

3. On the home server install and authenticate the Google Cloud CLI with permission to start, inspect, SSH to and stop this VM. Install `tmux`, `ss` (iproute2), `flock` and GNU `timeout`. Use the same OS user and default tmux socket for builders and the timer. Check interactive SSH once so that later connections work unattended.
4. Put these three settings in a private file at `~/.config/ai-projects/emulator-vm.env` on the home server. Replace the placeholders. Use plain assignments, optionally quoted, without expansions.

   ```sh
   EMULATOR_VM_INSTANCE='<instance>'
   EMULATOR_VM_ZONE='<zone>'
   EMULATOR_VM_PROJECT='<project>'
   ```

5. From the repo root, copy [the VM boot script](boot-emu.sh) to the SSH user's home directory. It starts only the dedicated AVD and releases the VM's adb server so the tunnel can take over.

   ```bash
   source ~/.config/ai-projects/emulator-vm.env
   gcloud compute scp .agents/skills/verify-ricknotes/boot-emu.sh "$EMULATOR_VM_INSTANCE:~/boot-emu.sh" \
     --zone="$EMULATOR_VM_ZONE" --project="$EMULATOR_VM_PROJECT"
   ```

6. Limit how long the VM may run at once, in case the home server is down and can't stop it. The VM must be off for this:

   ```bash
   gcloud compute instances set-scheduling '<instance>' --zone='<zone>' --project='<project>' \
     --max-run-duration=12h --instance-termination-action=STOP
   ```

## A second tablet

Builders that wait too long for the one tablet can get another, on a VM of its own. It may be on another Google account.

1. Set up a VM as above. Use the same size and the same emulator image, so results compare.
2. Wait until no chat holds the first tablet and every open RickNotes branch has this page's version of the helpers. Older helpers refuse the second tablet and look for the first one at its old address.
3. Put its settings in `~/.config/ai-projects/emulator-vm-2.env` (up to `-9` for more). The last two lines are optional and work in any of these files:

   ```sh
   EMULATOR_VM_INSTANCE='<instance>'
   EMULATOR_VM_ZONE='<zone>'
   EMULATOR_VM_PROJECT='<project>'
   # The gcloud configuration folder with this account's login, as a full path.
   EMULATOR_VM_GCLOUD_CONFIG='/home/<user>/.config/<folder>'
   # Asked before every start. Exit 0: may start. Anything else: may not, and its last line says why.
   EMULATOR_VM_START_CHECK='<command>'
   ```

That file is the switch. To go back to one tablet, stop the second VM, remove the file and close the `emu-tunnel-1` and `emu-tunnel-2` tmux sessions.

**Each chat reaches only the tablet it holds.** With two or more tablets, each has its own adb server, its own local ports and its own tunnel session (`emu-tunnel-1`, `emu-tunnel-2`).

None is on adb's usual port, so a plain `adb` finds no tablet at all instead of somebody else's. The helpers find the right one through the lock. Your own script goes through `run`, which refuses a chat without a turn:

```bash
bash .agents/skills/verify-ricknotes/helpers/emulator-lock.sh run bash my-drive.sh
```

Inside it, plain `adb` reaches the tablet you hold. **A script with a fixed `-s emulator-5554` fails there**, because each tablet has another serial. Leave `-s` out, or use the one `run` gives you:

```bash
adb -s "$ANDROID_SERIAL" shell input tap 100 200
```

**A tablet that can't be used doesn't hold up the line.** While its start check fails, the lock doesn't hand it out. When the check fails at boot, or its machine won't start, the chat loses that turn, and the lock leaves the tablet out for 15 minutes. `emulator-lock.sh who` says why.

**It stops by itself.** The timer stops each tablet's VM once nobody has held it, or waited for it, for 10 minutes, even while RickNotes sessions work. It looks every five minutes, so the VM is off 10 to 20 minutes after the last turn. `emulator-lock.sh waits` shows per day how long chats waited and held, to judge whether another tablet is worth its cost.

## Operation

Follow [Launch](SKILL.md#launch). With one tablet, reserve the tmux session `emu-tunnel` and local ports 5554 and 5555 for its VM. The helper retries dropped SSH forwards. Check `tmux capture-pane -pt emu-tunnel` locally for connection failures and `/tmp/emu.log` on the VM for boot failures. Keep identifying output private.

Run `shutdown.sh` to disconnect. The timer keeps a VM on only for the chat that holds its tablet or waits for one. For manual work follow the [launcher contract](../../../docs/workflow.md#emulator-vm-launcher-contract) when the timer is enabled. Without the timer, always stop the VM after disconnecting, including after a failed boot.

```bash
source ~/.config/ai-projects/emulator-vm.env
gcloud compute instances stop "$EMULATOR_VM_INSTANCE" --zone="$EMULATOR_VM_ZONE" --project="$EMULATOR_VM_PROJECT" -q
```

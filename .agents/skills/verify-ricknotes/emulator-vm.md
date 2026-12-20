# Run the RickNotes emulator on a Cloud VM

Use one dedicated Linux x86-64 Compute Engine VM with nested virtualization enabled, four or more vCPUs, at least 8 GB RAM and space for an Android SDK and AVD. Keep the emulator ports private. The home server needs SSH access only.

## VM setup

1. Install Java 17, the Android command-line tools under `$HOME/Android/Sdk/cmdline-tools/latest`, and the Linux libraries needed by the headless emulator. Give the SSH user access to `/dev/kvm` (the `kvm` group on Ubuntu). Log in again after changing groups.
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

## Operation

Follow [Launch](SKILL.md#launch). Reserve the tmux session `emu-tunnel` and both local ports for this one VM. The helper retries dropped SSH forwards. Check `tmux capture-pane -pt emu-tunnel` locally for connection failures and `/tmp/emu.log` on the VM for boot failures. Keep identifying output private.

Run `shutdown.sh` to disconnect. The timer handles VM costs only for registered builders and ticket sessions. For manual work follow the [launcher contract](../../../docs/workflow.md#emulator-vm-launcher-contract) when the timer is enabled. Without the timer, always stop the VM after disconnecting, including after a failed boot.

```bash
source ~/.config/ai-projects/emulator-vm.env
gcloud compute instances stop "$EMULATOR_VM_INSTANCE" --zone="$EMULATOR_VM_ZONE" --project="$EMULATOR_VM_PROJECT" -q
```

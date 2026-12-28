# UnifiedPush for wake-ups

The phone needs to wake promptly when the desk has a question or urgent news, without tying the app to Google Play Services or a hard-coded push server.

We use the official `org.unifiedpush.android:connector` library (3.x `PushService` API). The connector works with any installed distributor (such as ntfy) and handles Android 14+ sender identity requirements.

Push payloads are treated as untrusted wake hints only: `DeskPushService` ignores message content even when
decryption fails, and enqueues one expedited unique worker to fetch `needs` and `tasks` directly from the signed
door. The 15-minute WorkManager job runs the same sync so a dropped wake is late, not lost. The push endpoint is sent
only to the paired door and is never logged.

The price: the owner installs a distributor app (ntfy) and the build machine maintains the connector's dependency lock and checksum entries.

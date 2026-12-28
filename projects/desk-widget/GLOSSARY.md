# Glossary

| Word | Means |
|---|---|
| **Desk** | The owner's control desk: the private service that holds the task cards, usage and switches. Also the name of the widget that shows usage |
| **Door** | The public service in front of the desk. It passes a fixed list of calls, from a paired phone only |
| **Pairing** | Giving the desk this phone's public key, with a code that works once |
| **Card** | One task. `C24` is its ID, which is sent; `OR-24` its name, which is shown |
| **Label** | A card's importance: Important, Normal, Extra, Open or none |
| **Plan** | One AI company's subscription: Claude, Codex or Gemini. It has one or more **accounts** |
| **Window** | One of an account's two limits: 5 hours or a week. **Left** is what is unused, in percent |
| **Kept** | What jobs must leave of a plan for the owner |
| **Preset** | How much is kept just now: Normal, This 5h, This week, Use it all |
| **Job** | One of three roles an AI has: run, build, check |
| **Saved refill** | A Codex reset that can be used once, at a time the owner picks |
| **Box** | The small window beside a tapped place |
| **Guess** | A change shown before the desk has answered |
| **Press** | One tap that uses a saved refill. It has a random ID, so that sending it twice uses one refill |
| **Needs you** | Questions or cards waiting on the owner, shown at the top of Tasks and in notifications |
| **Wake** | An empty or untrusted push hint from UnifiedPush that makes the phone fetch `needs` and `tasks` (queued with `APPEND_OR_REPLACE`) |
| **Distributor** | The installed UnifiedPush app (such as ntfy) that holds the push connection and delivers wakes |
| **Calm it down** | The button at the end of the CPU box that asks the desk to reduce server load; called **Look into it anyway** when not hot |

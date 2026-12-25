# Save Chats on the agy route as plain text

agy starts each run with no memory, so a Chat step on that route sends the whole conversation as text. The saved
`chats.context` is therefore a plain list of entries, who said it and the text, marked `"format": "plain-1"`. It holds
no thinking blocks or tool calls, so any language model could read it. Once a question is answered, its searches and
their results are dropped and only the question and the answer stay. The prompt stays short without compaction, and a
follow-up that needs the Items again searches again.

This replaces [decision 0005](0005-keep-each-chats-model-conversation-as-saved.md) on the agy route. The Anthropic
route keeps it, because Claude needs its own blocks passed back unchanged.

**Trade-offs:** a Chat started on one route can be read but not continued on the other, and says so. Converting the old
ones would lose what made them worth keeping, for Chats that are rarely reopened. A follow-up can't see which Items an
earlier search found but the answer left out.

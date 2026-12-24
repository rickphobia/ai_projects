# 113: ConflictChoiceTest no longer fails now and then

**What to build:** "a second choice while the first is being made does nothing" failed on some CI runs and held up releases. It began a choice and expected it to be under way on the next line, but the files are sometimes moved before that. The test now keeps the threads for file work taken until it has looked.

**Blocked by:** None

**Status:** done

**Touches:** app-ink tests (`ConflictChoiceTest.kt`)

**Effort:** low

- [x] The first choice can't be done before the second one is tried
- [x] The app itself is unchanged

**Owner steps:** none.

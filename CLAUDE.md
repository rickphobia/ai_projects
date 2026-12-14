@AGENTS.md

## Claude Code only

- The loop's skills live in `.claude/skills/`: `/grill-with-docs` → `/to-spec` → `/to-tickets` → `/implement` (one ticket per session and PR). The full review for big changes is `/review-diff`.
- Opus 5.5, at the effort the ticket needs (see `docs/workflow.md`). The only agents started unasked: `/grilling`'s `fact-finder` lookups, and the sub-agents `/review-diff` and Design It Twice start by design.
- The `▶ Try this version` preview is published as an Artifact (`/implement` step 6).
- `.claude/settings.json` and `.claude/hooks/guard.sh` enforce the common secret and destructive-command cases.

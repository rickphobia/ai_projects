@AGENTS.md

## Claude Code only

- The loop's skills live in `.agents/skills/` (`.claude/skills` links to it for Claude Code): `/grill-with-docs` → `/to-spec` → `/to-tickets` → `/implement` (one ticket per session and PR). Reviews use `/review-diff` (`--spec-only` on small changes, both axes on big ones).
- Opus 5.6, at the effort the ticket needs (see `docs/workflow.md`). The only agents started unasked: `/grilling`'s `fact-finder` lookups, `/review-diff`'s sub-agents (Spec on every ticket, plus Standards on big changes), and Design It Twice.
- The `▶ Try this version` preview is published as an Artifact (`/implement` step 6).
- `.claude/settings.json` and `.claude/hooks/guard.sh` enforce the common secret and destructive-command cases. Codex (`.codex/hooks.json`) and Antigravity (`.agents/hooks.json`) run `guard.sh` via `.claude/hooks/guard-adapter.sh` once the project/workspace (and Codex `/hooks`, again after hook changes) is trusted.

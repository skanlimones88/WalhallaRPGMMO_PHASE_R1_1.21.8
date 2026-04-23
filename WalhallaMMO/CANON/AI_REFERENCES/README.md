# AI References — WalhallaMMO

Curated collection of leaked/public system prompts from leading AI coding agents,
archived here so that any AI assistant working on WalhallaMMO can orient itself
by studying how the top tools structure their own behavior.

**Source:** [elder-plinius/CL4R1T4S](https://github.com/elder-plinius/CL4R1T4S)
(forked to [ajsarage/CL4R1T4S](https://github.com/ajsarage/CL4R1T4S), 2026-04-22)

---

## When to read what

### If you're an AI working on this codebase for the first time
1. Read `../CLAUDE.md` (repo-level rules) first — it is the highest authority.
2. Read `../BASE_CONCEPT_v1.md` + `../CONCEPT_UPGRADE_v2.md` for game design.
3. If you want to understand *how* a senior AI agent thinks about file edits,
   tool selection, and commit hygiene, skim the relevant reference below.

### If you're using Codex (local) → read:
- **`OPENAI_Codex_Sep-15-2025.md`** (12KB) — latest Codex CLI system prompt
- **`OPENAI_Codex.md`** (6KB) — earlier Codex variant (useful for comparison)

These are the exact prompts OpenAI ships with Codex. If you are Skan (or any
Codex user) working on this repo, mirror the tool-use patterns and edit
discipline you find in them — *especially* Codex's preference for small,
incremental commits with verifiable build output.

### If you're using Claude (Claude Code, Opus 4.x, Sonnet) → read:
- **`ANTHROPIC_Claude_Code_03-04-24.md`** (1.6KB) — the concise Claude Code CLI prompt
- **`ANTHROPIC_Claude-Opus-4.7.txt`** (150KB) — the full Opus 4.7 behavioral prompt,
  including tool-use discipline, memory system design, and communication style

### If you're designing your own agent (OpenClaw, Claw, custom) → study:
- **`CURSOR_Cursor_Tools.md`** (7KB) — how Cursor structures tool descriptions
- **`CURSOR_Cursor_2.0_Sys_Prompt.txt`** (23KB) — full Cursor 2.0 system prompt
- **`CLINE_Cline.md`** (47KB) — Cline's full behavioral spec; strong patterns
  for multi-step autonomous execution
- **`DEVIN_Devin2_09-08-2025.md`** (51KB) — Devin's agent loop; instructive for
  long-running autonomous tasks with self-verification
- **`FACTORY_DROID.txt`** (17KB) — Factory's Droid agent; clean planning /
  execution split
- **`OPENAI_ChatGPT5-08-07-2025.mkd`** (28KB) — GPT-5 system prompt

---

## Why this directory exists

WalhallaMMO is worked on by multiple AI agents in rotation (Claude Code, Codex,
OpenClaw's Claw, etc.). Each agent has its own strengths and blind spots. By
keeping the reference prompts in-repo, any agent can:

1. Calibrate its expectations against how the *top-tier* agents behave
2. Adopt patterns that have been battle-tested at scale (tool descriptions,
   error handling, commit hygiene)
3. Avoid re-inventing agent discipline that Anthropic/OpenAI/Cursor already
   solved

**These files are reference material, not project requirements.** The project
requirements are in `../CLAUDE.md` and the CANON docs. When in doubt, the
CLAUDE.md rules win.

---

## Licensing note

The prompts in this directory were extracted from publicly-distributed AI
products via the upstream CL4R1T4S project. They are archived for research and
reference. No proprietary license attaches to system prompts exposed via the
products' public APIs.

---

## Update cadence

When a major new agent version ships (e.g., Claude Opus 5, Codex v2), re-sync
the relevant file(s) from upstream:

```bash
# Example: update the Codex prompt
gh api "repos/ajsarage/CL4R1T4S/contents/OPENAI/Codex_<NEW-DATE>.md" \
  --jq '.content' | base64 -d \
  > WalhallaMMO/CANON/AI_REFERENCES/OPENAI_Codex_<NEW-DATE>.md
```

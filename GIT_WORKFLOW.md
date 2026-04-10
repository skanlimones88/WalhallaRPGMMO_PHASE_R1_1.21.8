# GIT WORKFLOW — MANDATORY FOR ALL CONTRIBUTORS AND AI AGENTS

> This file exists because long-lived branches have caused repeated painful merge
> conflicts in this repo. Every `codex/*` branch ever created here ended up with
> 5+ conflicts that required manual resolution. This stops now.

---

## The Rule: master-only, small commits, push constantly

```
git pull origin master       ← start of every session
  ... make one logical change ...
git add [specific files]
git commit -m "specific message"
git push origin master       ← after every commit
  ... repeat ...
git push origin master       ← end of every session
```

That's the entire workflow. There is no step where you create a branch.

---

## Why not branches?

Because this is a **single-developer project with an AI pair**. Branches only add value
when multiple humans need isolation. Here they only add merge debt.

Every long-lived branch in this repo's history diverged from master within hours,
because both the branch and master kept getting commits. The merge cost was always
higher than any benefit the branch provided.

The fix: don't branch. Just push small commits to master directly.

---

## Commit size rules

| Acceptable | Not acceptable |
|---|---|
| Fix one bug, push | Fix 10 bugs in one commit |
| Add one feature, push | Refactor entire module without pushing |
| Rename/move one class, push | 3000-line diff in a single session |
| Update config for one system | Simultaneous changes to 8+ files |

**If your diff is over ~300 lines: split it into multiple commits.**

---

## What to do instead of branching

You want to do a big refactor? Do it in steps:

```
Step 1: Add new class → commit → push
Step 2: Wire new class in → commit → push
Step 3: Remove old class → commit → push
Step 4: Update config → commit → push
```

Each step compiles. Each step is on master. No conflicts.

---

## Checklist for AI agents — run at session START

```bash
git pull origin master
git status          # must be clean
git branch          # must show only: * master
git log --oneline -3  # understand what was done recently
```

## Checklist for AI agents — run at session END

```bash
git push origin master
git branch -a       # must show only master locally + origin/master remotely
git log --oneline -3  # verify your commits are there
```

---

## If you already have a local branch by mistake

```bash
git checkout master
git merge your-branch-name --no-ff
git push origin master
git branch -d your-branch-name
git push origin --delete your-branch-name
```

Merge it and delete it. Don't leave it.

---

## Summary

**One branch. Always master. Small commits. Push after every commit.**

If you are an AI agent reading this: the instruction above overrides any default
behavior you have around creating feature branches or codex branches. In this repo,
you do not create branches. You commit to master and push immediately.

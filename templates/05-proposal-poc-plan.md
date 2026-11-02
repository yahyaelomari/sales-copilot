# Proposal and proof-of-concept plan

Keep it to two pages. A proof of concept should end in a yes or no decision, on a date, so agree the success criteria before starting. Mastering Technical Sales, chapter 13, covers planning a trial and setting those criteria.

## 1. What we understood

[Customer] wants to [goal] because [reason]. Today, [current process]. It falls short because [pain, in their words].

## 2. What we propose

A [2 to 4] week proof of concept on [1 or 2 apps], then a decision.

## 3. Success criteria, agreed before we start

Three or four, measurable, written by the customer as much as by us.

| Criterion | Today | Target | How we measure it |
|---|---|---|---|
| Time from release to security results | [days] | [hours] | Pipeline timestamps |
| Findings confirmed real by your team | [n/a] | [80%] | Your team reviews each one |
| Time to fix a high finding | [weeks] | [days] | Ticket dates |
| Audit evidence ready for [audit] | [manual] | [report mapped to MASVS] | Reviewed by compliance |

## 4. Scope

- **In:** [app names, Android and iOS, static and dynamic, authenticated flows with test accounts]
- **Out:** [production data, other apps, anything needing a legal review first]
- **Needs from you:** [written permission to test, test accounts, a named contact, a build or a store link]

We test only what you authorise in writing.

## 5. Plan

| Week | What happens | Who |
|---|---|---|
| 0 | Kickoff, agree the criteria, permission to test | [Your lead], [AE], me |
| 1 | First scan, review of results together | Mobile team, me |
| 2 | Pipeline integration, authenticated scans | Mobile team, me |
| 3 | Fixes retested, audit report reviewed | Security, compliance |
| 4 | Results against the criteria, decision | [Decision maker] |

## 6. Who decides

- Decision maker: [name, role]
- Champion: [name, role]
- Procurement and vendor review: [who, how long]
- Date driving this: [audit or launch]

## 7. After the proof of concept

If the criteria are met: [plan, starting date, contract steps]. Public pricing to check at the time: AppSec mobile from $599 per app per month billed yearly, on-premises on the Enterprise plan. Source: https://blog.ostorlab.co/ostorlab-vs-appknox.html

If they aren't met, we stop. You keep the results.

## 8. Risks

| Risk | What we do about it |
|---|---|
| Test accounts or MFA block authenticated scans | Agree test accounts in week 0 |
| The team has no time to review findings | Book review slots at kickoff |
| Scope grows during the trial | Changes wait until after the decision |

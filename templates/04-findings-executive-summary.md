# One-page findings summary

For a CISO and executives. The first three lines must make sense alone: some readers stop there.

---

**Application:** [name and version]  **Scanned:** [date]  **Scanner:** [tool]  **Scope:** [static only, or static and dynamic]

## In one sentence

[N] findings, [N] of them high severity. The one to act on first is [finding], because [plain reason].

## What it means for the business

- [Most important risk, in plain words, for example: anyone holding the phone can inspect the running app and its data.]
- [Second risk.]
- [What we don't know yet, for example: whether the app handles card data, which decides how much of PCI DSS applies.]

## What to do, in order

| # | Action | Owner | Effort | Why first |
|---|---|---|---|---|
| 1 | [Set debuggable to false in release builds and add a pipeline check] | [Mobile lead] | [Hours] | [Small fix, removes a high finding] |
| 2 | | | | |
| 3 | | | | |

## Findings by control

| Severity | Finding | Count | MASVS | CWE | Relevant to |
|---|---|---|---|---|---|
| | | | | | |

## Limits of this review

- This is what the scan found, not proof that nothing else exists.
- Severity is [from the scanner, or a default, not a score for this deployment].
- "Relevant to" a regulation doesn't mean a breach of it. That depends on scope and is for your auditor to decide.

---

## Worked example

This one is real: a local static scan of InsecureBankv2, an intentionally vulnerable practice app, with MobSF on 2026-11-02. OXO couldn't run on my machine because it needs Docker Swarm. Code analysis returned no findings in this run, so this covers the manifest, certificate, tracker and secret checks only.

**Application:** InsecureBankv2 1.0  **Scanned:** 2026-11-02  **Scanner:** MobSF 4.6.5  **Scope:** static only

**In one sentence:** 16 findings, 7 of them high severity, and MobSF scores it 40 out of 100. The one to act on first is debugging left on in the released app: it's a small fix, and it makes every other attack easier.

**What it means for the business**

- Anyone holding the phone can inspect the running app and its data.
- Six screens and components are open to other apps on the phone, including the money transfer screen.
- We don't know from this scan whether real card data is involved, since it's a practice app.

**Findings by control**

| Severity | Finding | Count | MASVS | CWE | Relevant to |
|---|---|---|---|---|---|
| High | Debugging enabled in release | 1 | MASVS-RESILIENCE-4 | CWE-489 | PCI DSS 6.2.4, if card data |
| High | Runs on unpatched Android 4.0.3 (minSdk 15) | 1 | MASVS-CODE-1 | CWE-1104 | PCI DSS 6.3.3, if card data |
| High | StrandHogg 2.0 task hijacking | 4 | Not mapped | Not mapped | Not reviewed yet |
| High | Janus, v1 signature scheme | 1 | Not mapped | Not mapped | Not reviewed yet |
| Medium | Components exported without protection | 6 | MASVS-PLATFORM-1 | CWE-926 | PCI DSS 6.2.4, law 09-08 article 23, GDPR article 32 |
| Medium | Possible hardcoded secrets | 1 | MASVS-AUTH-1 | CWE-798 | PCI DSS 8.6.2, law 09-08 article 23, GDPR article 32 |
| Medium | Data included in backups | 1 | MASVS-STORAGE-2 | CWE-530 | Law 09-08 article 23, GDPR article 32 |
| Medium | Privacy trackers (3) | 1 | MASVS-PRIVACY-1 | CWE-359 | Law 09-08 article 3, GDPR article 5 |

Secrets are a "may contain" result from the scanner: check them by hand before presenting them as real.

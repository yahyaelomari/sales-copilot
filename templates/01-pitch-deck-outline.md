# Pitch deck outline

Eight slides, about ten minutes. One idea per slide. Use the customer's words from the brief wherever you can.

## 1. Title

[Customer name]: securing [the mobile app] between two penetration tests.
Prepared by Yahya El Omari, from Ostorlab's public documentation.

## 2. What we heard

Three bullets, in the customer's own words, taken from the brief:

- [Their situation, for example launching a mobile wallet in Q2]
- [Their pain, for example findings arrive after release]
- [Their constraint, for example Bank Al-Maghrib audit in June]

Say out loud: "Tell me if I've got any of this wrong." It's the most useful line in the deck.

## 3. Why it matters now

One number or one rule, not both.

- Number: Ostorlab's report on more than 500 top mobile banking apps found over 50% with hardcoded secrets, 46% with outdated libraries, and 20% still using cleartext HTTP. Source: https://blog.ostorlab.co/banking-report-2025.html
- Rule, for a Moroccan bank: Bank Al-Maghrib Directive n° 3/W/16 asks for a risk-based penetration testing programme every year, with internet-facing systems tested more than once a year and after any significant change. Source: https://ostorlab.co/solutions/banking-regulations/morocco-bam

## 4. The gap

A yearly test looks at one version. The app ships [N] versions a year. Everything between two tests goes untested.

Draw it: a timeline with two test dates and the releases in between.

## 5. What it looks like with Ostorlab

Three steps, no feature list:

1. Scan every release from the pipeline, or directly from the store. CI/CD guides cover GitHub, GitLab, Jenkins, Azure DevOps, CircleCI, Bitbucket and others. Source: https://docs.ostorlab.co/integrate/index.html
2. Get findings with evidence: screenshots, runtime logs and replayable steps for mobile. Source: https://blog.ostorlab.co/true-cost-false-positives-noisy-security-scan
3. Map them to the control the auditor asks about.

## 6. One finding, three readers

Take one real finding and show the chain. This is the slide people remember.

| | |
|---|---|
| Developer | [what's wrong and the fix] |
| CISO | [MASVS control, CWE, severity, relevant regulation] |
| Business owner | [what it means for customers and for the company] |

## 7. Proof

Pick what fits the prospect. Don't list everything.

- Bumble runs checks on every iOS and Android release, from CI and on schedule. Source: https://ostorlab.co/case-studies
- QMC reports cutting remediation time from 4 months to 1 week. Same source.

If you can't back a claim from a public page, leave it out.

## 8. Next step

One small step, with a date and a named owner.

"Let's scan one app, [app name], and review the results together with [name] by [date]. If the findings aren't useful, you've lost an hour."

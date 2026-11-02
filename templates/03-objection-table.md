# Objection table

Use the same four moves every time: acknowledge, answer, compare fairly, ask a question. Never disparage a competitor. It costs you trust and you can't fully verify their product from outside.

Run the copilot for a fresh answer: `POST /api/generate/objection`.

All of this is from public pages, fetched on 2026-11-02. Check the page before quoting a number.

| They say | You say | Back it with | Then ask |
|---|---|---|---|
| "We already do a yearly pentest." | That's a good base and I wouldn't drop it. A pentest checks one version, though, and you ship more than one. This covers what happens between two tests. | Bank Al-Maghrib asks for testing after any significant change: https://ostorlab.co/solutions/banking-regulations/morocco-bam | How many releases went out since your last test? |
| "We already use NowSecure." | Fair, and it's a serious product. According to Ostorlab's own comparison, the differences are prepaid tokens with unused ones refunded, unlimited free seats, and direct scans from the app stores. That's Ostorlab's view, so test it on your app. | https://blog.ostorlab.co/ostorlab-vs-nowsecure.html | What would you change about your current setup? |
| "We use MobSF, and it's free." | It's a good open-source tool, and I'd never tell you to throw it away. The questions are what your team spends on running it, and how it handles logged-in flows and backend APIs in your setup. Ostorlab's comparison is written from its own side, so test both on your app. | https://blog.ostorlab.co/ostorlab-vs-mobsf.html | Who maintains it today, and how much of their time goes there? |
| "It's too expensive." | I understand. There's a permanently free Community plan with unlimited Fast Scans, AI Pentest from $499 per assessment, and AppSec mobile at $599 per app per month billed yearly. So you can start small and judge from real results. | https://blog.ostorlab.co/ostorlab-vs-appknox.html. Confirm on the pricing page. | What does a late finding cost you today? |
| "Scanners give too many false positives." | That's a fair worry, because noise is what makes teams stop reading reports. Ostorlab's approach is to validate inside the scan and attach evidence, such as screenshots, runtime logs and replayable steps on mobile. Judge it on your own app, not on my word. | https://blog.ostorlab.co/true-cost-false-positives-noisy-security-scan | What did your last tool get wrong? |
| "We can't send our code or data to the cloud." | That's common in banking. There's an on-premises scanner, on the Enterprise plan. It's hybrid: scans run in your network while orchestration and reporting stay in Ostorlab's cloud, so check that against your rules. | https://blog.ostorlab.co/who-should-use-ostorlab.html and https://ostorlab.co/trust | What does your policy require exactly? |
| "Is my data used to train AI?" | Ostorlab says user data isn't used to train AI models. AI-powered scans do send work to an AI provider you choose at setup, and you can bring your own account. Fast, Full and Exhaustive scans need no AI provider. | https://ostorlab.co/trust and https://docs.ostorlab.co/tutorials/enable_ai_engine.html | Which scan types would your policy allow? |
| "Are you certified?" | Ostorlab completed a SOC 2 Type II audit by Prescient Assurance, which is an attestation report. I can't confirm ISO 27001 from public pages, so I'd check that rather than guess. | https://blog.ostorlab.co/ostorlab-soc2.html | Which certificates does your vendor process require? |
| "What's your uptime?" | The stated availability SLA is 99.5%. If you need more than that, it's a contract conversation. | https://docs.ostorlab.co/security/security.html | What does your policy ask for? |
| "We'll build it in-house." | You could. The question is who keeps it current as Android and iOS change. OXO, Ostorlab's scanning engine, is open source under Apache-2.0 if you want to see how it works. | https://blog.ostorlab.co/ostorlab-vs-mobsf.html | Who would own it in two years? |
| "It's not a priority right now." | That's fine, and I'd rather know. Is there a date when it becomes one, like an audit or a launch? | | Can I check back before then? |

## When you don't know

Say: "I don't know that yet, and I'd rather check than guess. I'll come back to you by [day]." In security sales, a guess that turns out wrong costs more than the pause.

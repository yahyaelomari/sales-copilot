# Discovery question bank

Pick 6 to 8 for a first call. Ask, then stop talking. The job on a first call is to understand, not to pitch.

Run the copilot first for a tailored list: `POST /api/generate/discovery` with a description of the prospect.

## MEDDPICC

MEDDICC comes from Andy Whyte's book. The extra P, paper process, is the common extension and matters a lot with banks.

**Metrics: what would success look like in numbers?**
- How long does a finding take to get fixed today?
- How many releases do you ship a year, and how many get a security test?
- What would you need to see in 90 days to call this worth it?

**Economic buyer: who can say yes and sign?**
- Who owns the risk for the mobile app?
- When you last bought a security tool, who signed it off?
- Is there a budget for this, or would it need one?

**Decision criteria: how will you compare options?**
- What would a good solution have to do that you can't do today?
- Is anything an absolute requirement, such as on-premises or data location?

**Decision process: how does a decision get made?**
- What happens between "we like it" and a signed contract?
- Who else needs to look at it, and when?
- Is there a date driving this, like an audit or a launch?

**Paper process: what does procurement need?**
- What security review do vendors go through?
- Roughly how long does a contract usually take here?

**Identify pain: what's actually hurting?**
- What happened that made you look at this now?
- What did your last penetration test say about the mobile app?
- What happens if this stays as it is for another year?

**Champion: who wants this to succeed?**
- Who on your team feels this most?
- If this goes well, who gets the credit? Who would take it to the decision maker?

**Competition: what else is on the table?**
- What are you using today, and what's it good at?
- Are you looking at anyone else, or at building this in-house?
- What would make you stay exactly as you are?

## SPIN

From memory of the general method: SPIN Selling isn't in my sources, so treat this as my own wording.

- **Situation:** How many apps do you publish? Who builds them? How do you test them today?
- **Problem:** Where does that process let you down? Do findings arrive too late?
- **Implication:** When a finding arrives after release, what does that cost you in rework and delay? What would a mobile incident mean with your regulator?
- **Need-payoff:** If each release were checked automatically, what would that free your team to do?

## By industry

Use the notes in `knowledge/customers/`: Moroccan banks, fintech and wallets, telecom, insurance.

## For a Moroccan bank

- How do you run the Directive 3/W/16 penetration testing programme, and who tests the app between two tests?
- Does the app offer m-wallet, and how do you evidence the authentication rules in the letter circular?
- Which of your systems are classified sensitive under law 05-20 and the DNSSI?
- Source for all three: https://ostorlab.co/solutions/banking-regulations/morocco-bam. Check the texts before quoting them.

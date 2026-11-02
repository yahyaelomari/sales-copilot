# AppSec Presales Copilot

A local AI assistant that helps a new sales engineer ramp up on a mobile application security product: from a technical finding to the business risk, with citations you can check.

Built from public documentation. Not affiliated with Ostorlab or any other vendor, and it has no access to anything internal.

## What it does

The core is one chain: **finding, then control (OWASP MASVS), then weakness (CWE), then regulation (PCI DSS, Moroccan law 09-08, GDPR), then business impact**.

- **Ask:** cited answers over the knowledge base, filtered by collection. "Not found in the sources" is a valid answer.
- **Explain a finding:** one scan finding explained for a developer, a CISO and a business owner. Sort a whole scan report through the table first.
- **Drafts:** discovery questions, objection answers, customer emails, and security questionnaire answers drafted only from the vendor's own public pages.
- **Evaluate:** one command scores retrieval and answers against a test set.
- **Templates:** ready-to-fill deck outline, question bank, objection table, findings summary, proposal and emails in [templates/](templates/).

## How it works

```
 Angular UI (chat, sources, filter, explainer, drafts)
      |  HTTP and server-sent events
 Spring Boot and Spring AI
   |-- Ingestion:  readers, chunker, ONNX embeddings
   |-- Retrieval:  meaning + exact words + exact IDs, merged by rank, then reranked
   |-- Answering:  prompt, Claude CLI model, citation check
   |-- Explainer:  reviewed mapping table, the exact texts it cites, and the model for prose
      |                                |
 Postgres with pgvector (Podman)   claude -p (no tools)
```

- **Facts live in a table, not in the model.** [findings.csv](src/main/resources/mapping/findings.csv) holds the chain. `scripts/ingest.sh check-mapping` fails if the table cites anything missing from the corpus, or a deprecated CWE.
- **Citations are checked by code.** An ID that was never sent, or a sentence with no citation, turns an answer to `UNVERIFIED`. This proves a citation points to a real passage, not that the passage supports the sentence.
- **Retrieved text is treated as untrusted.** It sits inside tags marked as data, the model runs with no tools, and the run is refused if the CLI reports any tools or connectors.

## Run it

You need Java 21, Maven, Node 22, Podman and a logged-in [Claude Code](https://claude.com/claude-code) CLI. There are no API keys.

```bash
# First time only. About 40 minutes, and it needs a network.
# Download PCI DSS v4.0.1 by hand first: free registration at pcisecuritystandards.org,
# saved as library/PCI-DSS-v4_0_1.pdf. Add private books with library/books.yaml, see books.example.yaml.
scripts/build-corpus.sh

./run.sh                          # backend on http://127.0.0.1:8090
cd frontend && npm install && npm start   # UI on http://127.0.0.1:4200
```

The first start downloads about 1 GB of models and native libraries, and later starts reuse them. If your Claude CLI isn't at the path in `application.properties`, change `presales.claude.command`.

## Test it

```bash
scripts/db.sh up && mvn test                  # backend tests, with real Postgres and embeddings
REAL_CLAUDE=1 mvn test -Dtest='Real*'         # the real CLI, uses your subscription
cd frontend && npx ng test --watch=false      # UI unit tests
BASE=http://127.0.0.1:4200 node e2e/ask.e2e.mjs   # real Chrome, real backend, accessibility scan
BASE=http://127.0.0.1:4200 node e2e/tools.e2e.mjs
scripts/evaluate.sh                           # retrieval score, free
scripts/evaluate.sh answers                   # plus answers, uses your subscription
```

## Results

From `scripts/evaluate.sh answers` on the full corpus of 25,166 chunks. The test set has 25 questions: 21 with a known source, and 4 traps with no answer in the corpus.

| | Vector search alone | Hybrid with reranker |
|---|---|---|
| Right source in the top 6 | 13/21 | **17/21** |
| Mean reciprocal rank | 0.48 | **0.72** |
| Exact IDs found | 3/5 | **5/5** |

| Answers | |
|---|---|
| Cited the right source | 17/21 |
| Every sentence verified | 18/21 |
| Refused the traps | 4/4 |

A small test set that I wrote myself: one question moves the score by about 5 points. It catches large regressions, and it is not a benchmark. Reworded questions are still weak (1 of 3 found).

## Known limits

- Public sources only: no pricing detail beyond the public pages, no internal docs, no CRM. A real sales engineer needs those.
- Passages retrieved for a question go to Claude to write the answer. Embeddings are local, but the tool is not fully offline.
- The mapping table was reviewed by someone new to this field. An expert should check it before any real use. A finding is "relevant to" a regulation, never a verdict on compliance.
- An English question can still miss a French legal text: the embedding model does not bridge the two languages, and the reranker only helps with what search already found.
- The corpus is a dated snapshot, and competitor pages are marketing.
- Ostorlab's open-source scanner, OXO, needs Docker Swarm, so it could not run under Podman here. The sample findings in [samples/](samples/) come from MobSF, on an intentionally vulnerable practice app. Its code analysis returned no findings in that run, so they cover the manifest, certificate, tracker and secret checks.
- Built for one user on one machine, and not deployed. The server listens on localhost only.

## How AI was used and verified

Built with Claude Code as a pair programmer, and Claude writes the answers at run time through the CLI.

Each feature had to prove itself before its commit: unit tests, tests against real Postgres and real embeddings, real model calls where it mattered, and a real Chrome with an accessibility scan for the UI. Real data caught what fixtures did not, including a sitemap with a malformed URL, article headings stripped as if they were page footers, and a deprecated CWE that came from memory.

At run time, the model only writes prose. The links in the chain come from a reviewed table, citations are checked by code, and generated text is a draft that a person reads before using.

## Credits and licences

- OWASP MASVS, MASTG, Mobile Top 10 and API Security Top 10: CC BY-SA 4.0, credited on every chunk.
- CWE: MITRE, under its terms of use.
- PCI DSS: PCI Security Standards Council, downloaded under its licence, local use only.
- Moroccan laws 09-08 and 05-20: public texts from the Ministry of Justice. DNSSI: DGSSI.
- GDPR: read from the copy on gdpr-info.eu, because EUR-Lex refuses automated downloads.
- Product and competitor pages: public pages, fetched with an honest user agent and respecting robots.txt. Each chunk keeps its URL and date.
- Embedding model: all-MiniLM-L6-v2. Reranker: cross-encoder/mmarco-mMiniLMv2-L12-H384-v1.
- Books stay local in the gitignored `library/` folder. They are never committed, and answers quote them only briefly.

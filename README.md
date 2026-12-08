# FPO Member & Shareholding Registry

A free, local tool for Farmer Producer Companies that keeps the **statutory member register** (with land and KYC), **share allotments and transfers with distinctive numbers**, the **board**, and **AGM/EGM and board meetings** with attendance and voting — and prints the registers and the AGM attendance and voting lists from one book.

Part of [Open MSME](https://sreenivas-sadhu-prabhakara.github.io/openmsme/) — open-source tools for micro and small businesses in India and the Philippines. Explainer: <https://sreenivas-sadhu-prabhakara.github.io/fpo-member-shareholding-registry/>

## What it does

- **Members** under sequential folios (M0001…), with the particulars a register of members needs (name, father/spouse, address, date of becoming a member, nominee, cessation date and reason), plus gender, produce, a KYC document (Aadhaar: last four digits only), PAN, and land parcels (survey no., village, acres or hectares, owned/leased/sharecropped). Each member is classed landless / marginal / small / other from operated land.
- **Share ledger**: allotments take the next block of distinctive numbers at face value, fully paid; transfers need a board-approval reference and an active member as transferee, and move the lowest numbers or the exact numbers named. Date-ordered, never edited — undo the last entry to correct. Holdings on any date come from replaying the ledger.
- **Cessation** is refused while the member still holds shares or still sits on the board.
- **Board**: elected (must be an active member), co-opted, or chief executive; DIN, appointment and leaving.
- **Meetings**: attendance limited to members holding shares on the day (general) or directors in office (board); per-person votes; ordinary and special majorities; quorum.
- **Registers** as printable pages and CSV: members, allotments, transfers, directors, land holdings; per meeting an attendance sheet and a voting list.
- **Checks**, each labelled Companies Act / FPO scheme norm / articles: board strength, elected director not a member, missing DIN, AGM due/overdue, quorum not met, resolutions without votes, members with no shares or no KYC, scheme minimum members, largest holding, share of small and marginal farmers.

## Who it's for

CEOs, accountants and company secretaries of Farmer Producer Companies in India, and the promoting institutions that help them keep their books.

## The named rules it implements

| Rule | Source |
| --- | --- |
| Members are producers or producer institutions; individual members vote one member, one vote | Companies Act 2013, Chapter XXIA (Producer Companies, inserted by the Companies (Amendment) Act, 2020; formerly Part IXA of the Companies Act, 1956) |
| Board of five to fifteen directors (editable) | Chapter XXIA |
| Shares pass only to active members, with board approval | Chapter XXIA and your articles — check them |
| First AGM within ninety days of incorporation (warning only) | Producer-company provisions — check current rules |
| Register of members | Section 88; form MGT-1, Companies (Management and Administration) Rules, 2014 (particulars, not the layout) |
| Nomination | Section 72 |
| Register of directors | Section 170 |
| Director Identification Number required | Section 152(3) |
| AGM within six months of year end, ≤ fifteen months apart; first within nine months of the first year end | Section 96 |
| Special resolution: for ≥ 3 × against | Section 114 |
| Board quorum: one third or two, whichever is higher | Section 174 |
| General-meeting quorum | Your articles (entered by you) |
| Meeting attendance registers | Secretarial Standards SS-1, SS-2 (ICSI) |
| Minimum members (300 plains / 100 NE and hilly), largest holding %, small and marginal farmer % — editable defaults 300, 10%, 50% | Central Sector Scheme for Formation and Promotion of 10,000 FPOs; NABARD/SFAC norms — check current guidelines |
| Marginal < 1 ha, small 1 to < 2 ha (editable) | Agriculture Census land classes |

## Install and run

Java 21+ and Maven. No runtime dependencies — the JDK's built-in `com.sun.net.httpserver` only; JUnit 5 is test scope.

```sh
mvn -q package
java -jar target/fpo-member-shareholding-registry.jar
# options
java -jar target/fpo-member-shareholding-registry.jar -addr 127.0.0.1:8133 -data ~/fpo.json
# tests
mvn -q test
```

Open <http://127.0.0.1:8080/>.

| Flag | Default | Meaning |
| --- | --- | --- |
| `-addr` | `127.0.0.1:8080` | Address to listen on (loopback only by default). |
| `-data` | `./fpo-member-shareholding-registry-data.json` | The local data file. |

Data lives in that one JSON file, written atomically with owner-only permissions; a refused change is rolled back, and a file whose share ledger does not replay is refused on opening. Money is integer paise; land is exact decimals. No outbound network calls of any kind.

Layout: `src/main/java/openmsme/fpo/domain` (pure rules, no I/O) · `src/main/java/openmsme/fpo/app` (JSON, file store, HTTP server) · `src/main/resources/web` (UI) · `docs/` (GitHub Pages explainer).

## Scope and accuracy

- A register-keeping aid, **not** legal advice and **not** an MCA filing tool: no annual return or e-forms, share certificates, minutes text, dividends or patronage bonus, or accounts.
- Shares are fully paid at face value: no partly paid shares, premium, or buy-back. Transfer consideration is recorded as entered.
- Voting is one vote per person present. Not modelled: proxies, postal ballot / e-voting, weighted voting for a company made only of producer institutions (set by its articles), retirement of directors by rotation, co-option limits.
- Only the AGM for the most recent financial year is checked for being overdue; earlier missed AGMs are not listed.
- Registers carry the particulars the Act asks for in this tool's own layout, not the prescribed form layout.
- Scheme thresholds and the board range are editable defaults — confirm against the current Act, your articles and the current scheme guidelines.
- One user on one machine; member data is personal data, so keep the file on a computer only company staff use. Only the last four digits of an Aadhaar number are stored.
- It knows only what you typed in.

MIT licensed.

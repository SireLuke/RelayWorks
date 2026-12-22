# RelayWorks: 4-4-1, PAR, and payment safety

## Status
Policy contract and utility functions only. RelayWorks does not yet integrate with a PAR ledger, wallet, payment provider, or live RAMS feed. No policy function mints or transfers value.

## Voluntary 4-4-1
- 4 hours primary work.
- 4 hours secondary work or education.
- 1 hour transit/intake/logistics.
- Participation is voluntary, never a compulsory schedule.
- 9 hours is a universal shift ceiling, not a target or required shift.
- Plans require explicit opt-in and must total no more than 9 hours.

## PAR policy parameters
- Candidate target float: population × 1.35 × R*, where R* is resource availability normalized to [0,1]; higher availability expands the target and scarcity contracts it.
- If RAMS supplies scarcity S* instead, use population × 1.35 × (1 − S*); never apply both transformations.
- Suggested smoothing: R*_t = alpha × R_t + (1 − alpha) × R*_(t−1). Pilot defaults are alpha=0.25 and max observation age=60 minutes; configure explicitly before production. Values are normalized to [0,1]. Observations require source system, source record ID, observation time, source version (optional), authenticated submitter, canonical payload hash, and raw/smoothed values. Duplicate source IDs with changed payloads and out-of-order timestamps are rejected. Missing or stale data returns no target float (fail closed). The current adapter accepts authenticated operator-attested data only; it is not yet a signed, independently verified RAMS feed.
- Transaction fee: 0.0002 × amount (0.02%).
- Marketplace ceiling: salePrice ≤ 1.15 × verifiedNetCost. Verified net cost includes documented legitimate costs/overhead.
- Qualifying small/medium PAR accounts: five full years of demurrage protection, followed by notice at the fifth anniversary and a full one-year grace interval. No charge during protection or grace. At or after the sixth anniversary, an inactive account may become eligible under a separately governed qualifying-activity rule; qualifying activity maintains protection. Eligibility is not automatic collection. Preserve the personal essential-needs (BSDM) reserve; no loss of account access or unconditional UBE due to inactivity. Eligibility thresholds, evidence, notice delivery, privacy/Sybil safeguards, hardship, appeals and ledger integration remain gated. RelayWorks exposes advisory defaults only and does not collect demurrage. The legacy API field `demurrageExemptionYears` is retained as an alias for earliest eligibility (6), not a mandatory expiry.
- Authority: Lucas's 2026-12-22 alignment ruling; canonical [PAN demurrage policy](https://github.com/SireLuke/PANoRAMic.os/blob/07bf9affe6e54516282f87648d38f9258750bbdf/docs/pillars/par/PAR_DEMURRAGE_AND_UBE.md) and [eligibility reference calculator](https://github.com/SireLuke/PANoRAMic.os/blob/07bf9affe6e54516282f87648d38f9258750bbdf/engine/par/demurrageEligibilityEngine.ts).
- Target float is a soft peg. Target changes do not mint currency. Keep target float, outstanding supply, and issuance authorization separate. Issuance is disabled in this integration; future issuance requires independently reconciled outstanding supply and explicit governance authorization.

## Payment safety
Task status PAID must not be treated as proof of settlement. A claimed settlement reference leaves the task in PAYOUT_PENDING; PAID is blocked until a verified payment-provider/reconciliation adapter exists. Before real payment flows, introduce an immutable payout/ledger record, provider reference, idempotency key, reconciliation, and role/tenant authorization. There is no payment-provider integration yet. The settlement reference is user-supplied and is not independently verified by RelayWorks; the payout remains flagged for reconciliation. The initial Prisma migration creates the full pre-alpha schema for a fresh database. For an existing database, inspect and baseline migration history rather than applying this initial migration blindly.

## Engineering invariants
- Task access is scoped by operatorId; worker access is additionally scoped by workerId.
- Only legal task transitions are accepted.
- JWT_SECRET must be configured and high-entropy; never fall back to a known development secret.
- Browser CORS origins are explicit and allow-listed.
- Never commit real environment files or credentials.
- Build and policy tests are required before merge.

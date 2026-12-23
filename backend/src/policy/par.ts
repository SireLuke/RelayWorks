// Aligned with PANoRAMic.os 5+1 small/medium-account protection policy.
// These are advisory policy defaults only; no eligibility or debit engine is wired here.
export const PAR_DEMURRAGE_PROTECTION_YEARS = 5;
export const PAR_DEMURRAGE_NOTICE_GRACE_YEARS = 1;
export const PAR_DEMURRAGE_EFFECTIVE_YEAR =
 PAR_DEMURRAGE_PROTECTION_YEARS + PAR_DEMURRAGE_NOTICE_GRACE_YEARS;
export const PAR_POLICY=Object.freeze({
 populationMultiplier:1.35,
 transactionFeeRate:0.0002,
 marketplaceMarkupCeiling:0.15,
 demurrageProtectionYears:PAR_DEMURRAGE_PROTECTION_YEARS,
 demurrageNoticeGraceYears:PAR_DEMURRAGE_NOTICE_GRACE_YEARS,
 demurrageEarliestEligibilityYear:PAR_DEMURRAGE_EFFECTIVE_YEAR,
 // Legacy API alias: earliest eligibility, not automatic expiry of protection.
 demurrageExemptionYears:PAR_DEMURRAGE_EFFECTIVE_YEAR,
 demurrageQualifyingActivityMaintainsProtection:true,
 demurrageAutomaticChargeEnabled:false
});
export function calculateTargetFloat(population:number,resourceAvailability:number):number {
 if(!Number.isFinite(population)||population<0) throw new RangeError("population must be finite and non-negative");
 if(!Number.isFinite(resourceAvailability)||resourceAvailability<0||resourceAvailability>1) throw new RangeError("resourceAvailability must be in [0,1]");
 return population*PAR_POLICY.populationMultiplier*resourceAvailability;
}
export function calculateTransactionFee(amount:number):number {
 if(!Number.isFinite(amount)||amount<0) throw new RangeError("amount must be finite and non-negative");
 return amount*PAR_POLICY.transactionFeeRate;
}
export function maximumMarketplacePrice(verifiedNetCost:number):number {
 if(!Number.isFinite(verifiedNetCost)||verifiedNetCost<0) throw new RangeError("verifiedNetCost must be finite and non-negative");
 return verifiedNetCost*(1+PAR_POLICY.marketplaceMarkupCeiling);
}
export function smoothResourceAvailability(current:number,previousSmoothed:number,alpha:number):number {
 for(const [name,value] of [["current",current],["previousSmoothed",previousSmoothed]] as const) if(!Number.isFinite(value)||value<0||value>1) throw new RangeError(name+" must be in [0,1]");
 if(!Number.isFinite(alpha)||alpha<=0||alpha>1) throw new RangeError("alpha must be in (0,1]");
 return alpha*current+(1-alpha)*previousSmoothed;
}

/**
 * Issuance is deliberately not implemented here. A target float is an indicator,
 * never authority to mint. Any future issuance service must separately reconcile
 * outstanding supply, signed governance approval, limits, and an auditable ledger.
 */
export const PAR_ISSUANCE_POLICY = Object.freeze({
  enabled: false,
  requiresFreshRamsObservation: true,
  requiresOutstandingSupplyReconciliation: true,
  requiresExplicitAuthorization: true
});

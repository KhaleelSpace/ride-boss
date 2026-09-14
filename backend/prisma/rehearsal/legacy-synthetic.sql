-- Synthetic legacy data for disposable PostgreSQL 16 migration rehearsal only.
-- These rows are not copied from production. emailVerified=true below is a
-- fixture state needed to exercise provisioning; it is NOT evidence of a real
-- Google sign-in or verification event.

INSERT INTO "User" (
  "id", "googleSub", "email", "emailVerified", "name", "accountStatus", "createdAt", "updatedAt", "lastLoginAt"
) VALUES
  ('rehearsal-owner-user', 'synthetic-owner-google-sub', 'khaleelspace@gmail.com', true, 'Synthetic Owner', 'PENDING_PAYMENT', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('rehearsal-kaleem-user', 'synthetic-kaleem-google-sub', 'webkaleem@gmail.com', true, 'Synthetic Cancelled Co-Admin', 'PENDING_PAYMENT', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('rehearsal-payer-a', 'synthetic-payer-a', 'payer-a@example.invalid', true, 'Synthetic Payer A', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('rehearsal-payer-b', 'synthetic-payer-b', 'payer-b@example.invalid', true, 'Synthetic Payer B', 'ACTIVE', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "Plan" (
  "id", "name", "pricePaise", "durationDays", "isEnabled", "displayOrder", "isArchived", "createdAt", "updatedAt"
) VALUES (
  'rehearsal-plan-3', 'Synthetic 3 Days', 7900, 3, true, 1, false, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "Membership" (
  "id", "userId", "status", "startDate", "expiryDate", "createdAt", "updatedAt"
) VALUES
  ('rehearsal-membership-a', 'rehearsal-payer-a', 'ACTIVE', CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
  ('rehearsal-membership-b', 'rehearsal-payer-b', 'ACTIVE', CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "Payment" (
  "id", "orderId", "userId", "planId", "amountPaise", "currency",
  "planNameSnapshot", "pricePaiseSnapshot", "durationDaysSnapshot", "status",
  "provider", "utr", "upiIdUsed", "isMembershipApplied", "membershipAppliedAt",
  "createdAt", "updatedAt", "verifiedAt"
) VALUES
  (
    'rehearsal-payment-a', 'REHEARSAL_ORDER_A', 'rehearsal-payer-a', 'rehearsal-plan-3', 7900, 'INR',
    'Synthetic 3 Days', 7900, 3, 'SUCCESS', 'UPI_MANUAL', 'SYNTH-REF-001',
    'SYNTHETIC_REHEARSAL_MARKER', true, CURRENT_TIMESTAMP - INTERVAL '1 hour',
    CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP - INTERVAL '1 hour'
  ),
  (
    'rehearsal-payment-b', 'REHEARSAL_ORDER_B', 'rehearsal-payer-b', 'rehearsal-plan-3', 7900, 'INR',
    'Synthetic 3 Days', 7900, 3, 'SUCCESS', 'UPI_MANUAL', 'Transaction ID: SYNTHREF001',
    'SYNTHETIC_REHEARSAL_MARKER', true, CURRENT_TIMESTAMP - INTERVAL '1 hour',
    CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP - INTERVAL '1 hour'
  );

INSERT INTO "MembershipGrant" (
  "id", "userId", "membershipId", "paymentId", "source", "planId",
  "planNameSnapshot", "pricePaiseSnapshot", "durationDaysSnapshot", "newExpiry", "createdAt"
) VALUES
  ('rehearsal-grant-a', 'rehearsal-payer-a', 'rehearsal-membership-a', 'rehearsal-payment-a', 'PAYMENT', 'rehearsal-plan-3', 'Synthetic 3 Days', 7900, 3, CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP),
  ('rehearsal-grant-b', 'rehearsal-payer-b', 'rehearsal-membership-b', 'rehearsal-payment-b', 'PAYMENT', 'rehearsal-plan-3', 'Synthetic 3 Days', 7900, 3, CURRENT_TIMESTAMP + INTERVAL '2 days', CURRENT_TIMESTAMP);

INSERT INTO "AppConfig" (
  "id", "merchantDisplayRef", "upiId", "paymentMode", "paymentDisplayName",
  "paymentInstructions", "upiEnabled", "updatedAt"
) VALUES (
  'singleton_config', 'STAGING_PAYMENT_DISABLED', 'STAGING_PAYMENT_DISABLED', 'UPI_MANUAL',
  'Ride Boss Staging', 'Synthetic rehearsal only. External payment handoff is disabled.', false, CURRENT_TIMESTAMP
);

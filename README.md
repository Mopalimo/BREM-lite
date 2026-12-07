# BREM Lite

BREM Lite is a native Android recordkeeping tool for service providers and service recipients. It helps both sides manage and track agreements, balances and payment reports; BREM Lite does not issue, fund, move or hold money.

## Technology
- Kotlin and Jetpack Compose
- Room for offline-first local records
- DataStore for persistent app preferences
- Android-only native application

## Product foundations
- Separate service-provider and service-recipient experiences
- Customer access is invitation-only
- Tanzanian shilling (TZS) display
- Kiswahili and English interface
- No demo customer, loan or repayment records
- Money is exchanged directly between the service provider and recipient; BREM Lite records agreements and payment reports but never provides, moves or holds funds

## Loan agreement workflow
1. The service provider prepares an offer with principal, monthly interest rate, duration (days, weeks, months or years), due date and cash/mobile-money disbursement method.
2. The service recipient reviews the terms and accepts or declines the offer. A new offer stays pending until the customer responds.
3. A loan is treated as accepted only after customer confirmation.
4. The customer can submit a payment report with amount, claimed payment date, payment method, transaction reference, SMS text and/or an evidence file.
5. The service provider reviews the report and confirms or declines it with a reason. Only confirmed reports reduce the recorded balance.
6. A screenshot or SMS is supporting evidence, not automatic proof that money was received. The service provider must verify receipt independently.

## Interest convention
The current calculation helper uses flat/simple interest at the agreed monthly rate. Days and weeks are prorated using a 30-day month; years are 12 months. The customer must be shown the principal, rate, duration, interest and total payable before accepting. Do not silently change this convention to compound interest.

## Local data and migration
- Room database schema version: 2.
- Register `BremDatabase.MIGRATION_1_2` with the Room database builder. The migration preserves existing records, marking legacy loans as already accepted and legacy repayments as already confirmed.
- Copy selected evidence into app-private storage and save the resulting private file path in `evidencePath`; do not store temporary picker URIs as permanent evidence references.
- Service-provider/customer authorization must be enforced by the authenticated account/session layer. DAO methods and local state checks are not a security boundary.

## Build
Open this repository in Android Studio with JDK 17 and Android SDK 35 installed, then sync the Gradle project and run the app configuration.

The project remains in development and testing. The cloud invitation and loan-offer backend is deployed to the separate BREM Supabase project, and the Android service-provider/recipient flows are implemented in the open feature pull requests. End-to-end tests on real Android devices, full payment-evidence picker/review UI, immutable audit-event history, backup/restore, and signed release APK verification remain outstanding.


## BREM customer accounts and invitations

BREM uses a **separate Supabase project** for cloud customer accounts. Do not point this app at the GUNX SMART BUSINESS Supabase project.

### Account flow

- A service provider registers with their email and password. A database trigger creates the lender profile.
- The service provider saves a recipient's name and phone locally. NIDA remains encrypted on the lender's device and is never included in the customer invitation request.
- The service provider creates a one-time invitation. The server returns a customer ID such as `BRM-A1B2C3D4` and a shareable HTTPS link.
- The invitation expires after 72 hours. The customer opens it in BREM Lite and creates their own password.
- The customer signs in with their BREM customer ID and password. There is no open customer self-registration.
- Service recipients see only their own cloud profile and loan offers. They cannot switch into the lender dashboard.
- The customer must review the loan terms and confirm them before the offer becomes accepted. Accepted terms are immutable; a change requires a new offer.
- The service provider's local Room records remain offline-first. Cloud account and loan-offer actions require a configured BREM backend and an authenticated lender session.

### Cloud setup (separate project required)

1. Create a new Supabase project specifically for BREM Lite. Keep GUNX's existing project separate.
2. Apply `supabase/migrations/20261205220000_brem_customer_accounts.sql`.
3. Deploy the functions under `supabase/functions/`:
   - `create-customer-invite`
   - `customer-invite`
   - `accept-customer-invite`
   - `create-loan-offer`
   - `respond-loan-offer`
4. Keep `SUPABASE_SERVICE_ROLE_KEY` (or the project's server-side secret equivalent) only in Supabase Edge Function secrets. Never add it to Android, GitHub source, or a public build variable.
5. Configure the Android redirect scheme `brem-lite://invite` only in the Android app. The invite landing page opens this deep link.
6. Set the Android build properties locally or in the build environment:
   - `BREM_SUPABASE_URL`
   - `BREM_SUPABASE_PUBLISHABLE_KEY`

Example local Gradle properties (keep this file out of Git):
```properties
BREM_SUPABASE_URL=https://YOUR-BREM-PROJECT.supabase.co
BREM_SUPABASE_PUBLISHABLE_KEY=sb_publishable_YOUR_KEY
```

The public customer-invite landing page and invite-acceptance function are configured with JWT verification disabled because the invitation token is their one-time credential. The lender and loan functions require a signed-in user JWT. The service secret is used only inside those trusted functions.

### Verification checklist

- Register two different service-provider accounts; each must see only their own customers.
- Create an invitation; verify it expires after 72 hours and a resend invalidates the older pending link.
- Activate an invitation on a second Android device; verify the customer chooses their own password and receives the generated BREM ID.
- Attempt to reuse the same invitation; it must be rejected.
- Sign in as the customer; verify only that customer's profile and offers appear.
- Attempt to sign in as a customer and access service-provider-only screens or another customer's offer; it must be denied.
- Accept an offer; verify the response timestamp and accepted terms hash are saved.
- Try to change accepted loan terms; the database trigger must reject the change.
- Confirm NIDA is not sent to the cloud or included in the invitation URL.
- Test the service provider's offline local records with internet disabled.

**Deployment status:** The BREM-specific Supabase project `lyzchebmehgcbfbmjmhb` is active. The customer-account schema migration and five customer/loan Edge Functions have been deployed there. This project is separate from GUNX SMART BUSINESS. Android sign-in, invitation activation, and real customer/lender workflows still require end-to-end testing.

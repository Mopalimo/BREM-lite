# BREM Lite

BREM Lite is a native Android loan-management app for lenders and their customers.

## Technology
- Kotlin and Jetpack Compose
- Room for offline-first local records
- DataStore for persistent app preferences
- Android-only native application

## Product foundations
- Separate lender and customer experiences
- Customer access is invitation-only
- Tanzanian shilling (TZS) display
- Kiswahili and English interface
- No demo customer, loan or repayment records
- Money is exchanged directly between lender and borrower; BREM Lite records agreements and payment reports but never moves or holds funds

## Loan agreement workflow
1. The lender prepares an offer with principal, monthly interest rate, duration (days, weeks, months or years), due date and cash/mobile-money disbursement method.
2. The customer reviews the terms and accepts or declines the offer. A new offer stays pending until the customer responds.
3. A loan is treated as accepted only after customer confirmation.
4. The customer can submit a payment report with amount, claimed payment date, payment method, transaction reference, SMS text and/or an evidence file.
5. The lender reviews the report and confirms or declines it with a reason. Only confirmed reports reduce the recorded balance.
6. A screenshot or SMS is supporting evidence, not automatic proof that money was received. The lender must verify receipt independently.

## Interest convention
The current calculation helper uses flat/simple interest at the agreed monthly rate. Days and weeks are prorated using a 30-day month; years are 12 months. The customer must be shown the principal, rate, duration, interest and total payable before accepting. Do not silently change this convention to compound interest.

## Local data and migration
- Room database schema version: 2.
- Register `BremDatabase.MIGRATION_1_2` with the Room database builder. The migration preserves existing records, marking legacy loans as already accepted and legacy repayments as already confirmed.
- Copy selected evidence into app-private storage and save the resulting private file path in `evidencePath`; do not store temporary picker URIs as permanent evidence references.
- Customer/lender authorization must be enforced by the authenticated account/session layer. DAO methods and local state checks are not a security boundary.

## Build
Open this repository in Android Studio with JDK 17 and Android SDK 35 installed, then sync the Gradle project and run the app configuration.

The project is at its foundation stage. Invitation activation, authenticated multi-user synchronization, full payment-evidence picker/review UI, immutable audit-event history, backup/restore, automated tests and release APK verification remain to be completed.

# BREM Lite — Customer Registration & Loan Confirmation

Status: implementation specification for the Android app. This document is not a claim that the screens or database are already implemented.

## 1. Lender dashboard

Add two primary actions:
- **Sajili Mteja** — creates a customer profile.
- **Mkopo Mpya** — creates a loan for an existing customer.

Customer list should support search by name, phone, or customer ID. Show empty states rather than demo records.

## 2. Customer registration

Required fields:
- Full name
- Mobile phone number
- NIDA number

Optional fields:
- Residential address/location
- Alternate contact (only if the lender needs it)

On save:
1. Validate required fields and normalize the phone number.
2. Check duplicate customer ID/NIDA within the lender's own local account.
3. Generate a unique customer ID.
4. Save locally first (offline-first); synchronize when connectivity returns.
5. Show the customer record and a shareable, single-customer invitation link.

Do not expose a customer's NIDA in the invitation URL, logs, notifications, or other customers' screens. Store sensitive values securely and restrict access to the lender and that customer.

## 3. Customer account activation

The lender shares the invitation link with the customer. The customer:
1. Opens the link and sees only the lender/business identity and their own invitation.
2. Confirms their phone number using a verification step when online verification is configured.
3. Creates their own password/PIN; never send a permanent password in plain text.
4. Receives a customer account ID and can sign in to their personal dashboard.

Invitation tokens must be random, single-use, expire, and be revocable. The app must not allow a customer to browse lender dashboards, other customers, or other loans.

## 4. New loan form

The lender selects a registered customer, then enters:
- Principal amount (TZS)
- Monthly interest rate (%)
- Duration (months)
- Start/disbursement date
- Repayment schedule (derived and displayed before saving)
- Service provider phone number

Validate positive amount, non-negative interest, valid duration, and a valid phone number. Display the calculation breakdown clearly before the lender submits.

## 5. Customer loan review and acceptance

A new loan starts in **PENDING_CUSTOMER_CONFIRMATION**. It is not treated as accepted/disbursed.

Customer sees:
- Lender/business name
- Principal amount
- Monthly interest rate
- Duration
- Total interest and total repayment
- Installment amount and due dates
- Service provider phone number
- Terms and a clear **Kubali Mkopo** / **Kataa** action

The customer must actively accept or reject. Record the decision, timestamp, loan version, and terms snapshot. If the lender changes amount, rate, duration, or schedule after sending, invalidate the old acceptance and request confirmation again.

Only after acceptance may the loan move to **ACCEPTED**. Disbursement remains a separate lender action and status.

## 6. Suggested loan statuses

DRAFT -> PENDING_CUSTOMER_CONFIRMATION -> ACCEPTED -> DISBURSED -> ACTIVE -> PAID

Alternative terminal/review states:
- REJECTED_BY_CUSTOMER
- EXPIRED
- CANCELLED
- DEFAULTED (only under a documented lender workflow)

Never silently change a pending loan to accepted.

## 7. Privacy and access control

- Lender account can access only its own customers and loans.
- Customer account can access only the customer profile and loans explicitly linked to that account.
- Customer cannot access lender reports, balances, other customers, or internal notes.
- Mask NIDA in ordinary views; reveal only when necessary and authorized.
- Keep an audit trail for customer creation, invitation, loan edits, acceptance/rejection, disbursement, repayment, and cancellation.
- Do not include NIDA or full sensitive profile data in analytics/crash logs.

## 8. Offline-first behavior

Customer records and draft loans may be created offline and queued for sync. Customer confirmation requires a trusted server-side record and must not be fabricated offline. Resolve sync conflicts without overwriting an existing accepted loan or its audit trail.

## 9. Acceptance criteria

- Lender can register a customer with name, phone, and NIDA.
- Saved customer receives a unique ID.
- Lender can create a loan linked to that customer.
- Customer link opens a customer-only activation/review flow.
- Customer creates their own credential; no shared plaintext password.
- Customer can accept or reject the exact loan terms.
- Lender sees the decision and timestamp.
- Any material loan edit requires fresh acceptance.
- Customer cannot view lender dashboard or another customer's data.
- Empty database shows zero/empty states, never sample records.

## 10. Implementation note

Before wiring these screens into the existing app, map the current Android package structure, navigation, persistence layer, and authentication implementation. Integrate into the existing architecture rather than replacing the dashboard or introducing a second database/auth system.

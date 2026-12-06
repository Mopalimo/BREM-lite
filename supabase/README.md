# BREM Lite cloud backend

This folder contains the separate BREM Lite Supabase schema and Edge Functions. It must be deployed to a **new BREM project**, never to the GUNX SMART BUSINESS project.

## Deploy

The separate BREM Lite Supabase project is already created (`lyzchebmehgcbfbmjmhb`). The current schema migration and Edge Functions have been deployed there. For a fresh environment, after creating a separate project and setting its project reference:

```bash
supabase link --project-ref YOUR_BREM_PROJECT_REF
supabase db push
supabase functions deploy create-customer-invite
supabase functions deploy customer-invite
supabase functions deploy accept-customer-invite
supabase functions deploy create-loan-offer
supabase functions deploy respond-loan-offer
```

The platform supplies `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` to Edge Functions; the functions also accept `SUPABASE_SECRET_KEY` as a server-only fallback. Never put either server secret into the Android app or repository.

## Function access

- Public, one-time invitation-token routes: `customer-invite` (GET landing page) and `accept-customer-invite` (POST activation). Their function-level JWT check is disabled intentionally; the invitation token is random, hashed in the database, expires, and can be used once.
- Authenticated lender route: `create-customer-invite`.
- Authenticated lender route: `create-loan-offer`.
- Authenticated customer route: `respond-loan-offer`.

The service-role client validates the caller's user JWT before privileged work. Keep the database RLS policies enabled as defense in depth.

## Customer login ID

A customer is assigned a server-generated code like `BRM-1A2B3C4D`. The app maps that code to a private, non-deliverable Auth email internally; the customer only needs their BREM ID and the password they create. This avoids SMS OTP costs and does not require the customer to own an email address.

## Personal data

The invitation service receives only customer name and phone. NIDA is intentionally not sent to Supabase. The lender's Android app encrypts NIDA locally with Android Keystore AES-GCM.

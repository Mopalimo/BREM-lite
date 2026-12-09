# Android release signing and Google Sign-In checklist

## Release signing safety

The app's release signing configuration is optional and reads credentials from Gradle properties or environment variables. Never commit a keystore, password, service-role key, or Google client secret to this repository.

Generate the upload/release keystore on a trusted computer:

```bash
keytool -genkeypair -v -keystore brem-release-key.jks -keyalg RSA -keysize 4096 -validity 10000 -alias brem-release
```

Keep the keystore and its passwords in at least two secure, separate backups. Losing the key can prevent updates to an app distributed outside a managed signing service. Do not send the keystore or passwords in chat.

For a local release build, provide these environment variables to Gradle:

- `BREM_RELEASE_STORE_FILE`
- `BREM_RELEASE_STORE_PASSWORD`
- `BREM_RELEASE_KEY_ALIAS`
- `BREM_RELEASE_KEY_PASSWORD`

Then run:

```bash
./gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`. If signing values are absent, the release variant is intentionally not signed; do not distribute it.

## Optional GitHub Actions signed release artifact

After the keystore has been generated and backed up securely, add the repository Actions variable `BREM_RELEASE_SIGNING_ENABLED=true`, then add these repository Actions secrets:

- `BREM_RELEASE_KEYSTORE_BASE64` — Base64 encoding of the keystore file.
- `BREM_RELEASE_STORE_PASSWORD`
- `BREM_RELEASE_KEY_ALIAS`
- `BREM_RELEASE_KEY_PASSWORD`

The Android workflow will then build and upload a signed release APK. The keystore is decoded only into the temporary GitHub Actions runner and is not written to the repository. Without all four secrets, CI builds only the debug APK.

## Google Sign-In live configuration

The Android code opens the Supabase Google OAuth endpoint and handles the `brem-lite://auth/callback` return URI. A successful code build does not prove OAuth works; provider configuration and a real-device test are still required.

1. In Google Cloud Console, configure an OAuth client for the Supabase Auth callback URL shown by the BREM Supabase project's Google provider settings.
2. In BREM Supabase Auth Providers, enable Google and enter the Google OAuth client ID and client secret.
3. In Supabase Auth URL Configuration, allow the exact redirect URI `brem-lite://auth/callback`.
4. Confirm the Android manifest registers that URI.
5. On a physical Android phone, tap Google sign-in, complete Google's consent/sign-in, return to BREM Lite, and verify the lender account opens.
6. Verify a customer account cannot use the lender Google sign-in route and that sign-out clears the session.

Do not use GUNX credentials or its Supabase project for BREM Lite.

## Device test checklist before database testing

- Install the same build on two Android phones.
- Check app launch, navigation, Swahili/English switching, dark/light mode, and screen rotation.
- Check local customer/loan entry and local persistence after closing/reopening the app.
- Test airplane mode/offline behavior and confirm queued work is retained.
- Check Google Sign-In on the lender phone after provider configuration.
- Record screenshots, Android version, device model, build commit, and any error text.

These checks do not replace the later Supabase test-database integration suite for customer, loan, repayment, tenant-isolation, concurrency, and cross-device cloud synchronization.

# Play release

Release tags (`v*`) build a signed Android App Bundle (`.aab`) and attach it to the GitHub release. Debug APKs are built and uploaded as a workflow artifact for every run.

## Create an upload key

Create the upload key once and keep a protected backup. Losing it can block future Play updates.

```bash
keytool -genkeypair -v \
  -keystore ook-upload.jks \
  -alias ook-upload \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 ook-upload.jks
```

Add the base64 output and the key details as GitHub Actions repository secrets:

| Secret | Value |
|---|---|
| `OOK_UPLOAD_KEYSTORE_BASE64` | Base64 output from the command above |
| `OOK_UPLOAD_STORE_PASSWORD` | Keystore password |
| `OOK_UPLOAD_KEY_ALIAS` | `ook-upload` (or the alias chosen above) |
| `OOK_UPLOAD_KEY_PASSWORD` | Key password |

The workflow writes the decoded key to the runner's temporary directory. Signing values are read from environment variables and are not stored in the repository. A `v*` release build stops if the keystore secret is missing; configure all four secrets before creating a release tag.

For a local signed bundle, set `OOK_UPLOAD_STORE_FILE`, `OOK_UPLOAD_STORE_PASSWORD`, `OOK_UPLOAD_KEY_ALIAS` and `OOK_UPLOAD_KEY_PASSWORD` in the shell, then run `./gradlew bundleRelease`. Without those variables Gradle can still build an unsigned bundle for inspection, but it cannot be uploaded to Play.

## Play Console setup still required

- Enroll the app in Play App Signing and register this upload certificate.
- Complete and review `docs/privacy-policy.md`, fill in the publisher and contact details, publish it on a public HTTPS page, add its link in the app and Play listing, and complete the Data Safety and Foreground Service declarations in Play Console. Google requires a public, globally accessible policy page and an in-app policy link; see [Google Play's User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311) and [app preparation guide](https://support.google.com/googleplay/android-developer/answer/9859455).
- Review the Play Console security report for the app's support of cleartext HTTP/FTP connections.

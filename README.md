# JebKhata

A pocket money and udhaar tracker for Android. It keeps spending and udhaar (money lent to or borrowed from friends) apart, so your spending numbers stay honest, and it makes clean udhaar statements you can send on WhatsApp.

"JebKhata" is a working name. Change `app_name`, the `appLabel` placeholder in `app/build.gradle.kts` and the statement footer in `domain/Statement.kt` to rename it.

## What it does

- **Home:** spendable money for the month, a reminder for the most urgent udhaar, and every entry grouped by day.
- **Add entry:** expense, income or udhaar. The amount box accepts sums like `250+150-50`.
- **Udhaar:** net udhaar, who owes you and whom you owe. Oldest unpaid comes first. Filters for They owe, I owe and Due this week.
- **Person page:** balance, totals, every entry with the running balance, due date, WhatsApp reminder, and write off.
- **Share statement:** a clean image or PDF, with or without reasons and running balance, sent through WhatsApp.
- **Stats and Budgets:** spending by category, monthly limits with warnings at 90% and over.
- **More:** your name, categories, accounts (Cash, Bank, JazzCash, Easypaisa), PIN lock, backup and restore.

- **Account (optional):** sign in with Google or email + password to keep a copy of your data online. On a new phone, sign in and your history comes back.

Everything is stored on the phone first, in SQLite, so the app works fully offline. No ads. An account is optional: without one, nothing leaves the phone.

## Balance rules

```
net(person)  = you gave - you got - written off     (positive: they owe you)
spendable    = all income - all spending - sum of net(person)
```

- Lending is not spending, but it lowers spendable until the money comes back.
- Borrowing is not income, but it raises spendable until you pay back.
- Writing off udhaar adds a "Lost udhaar" expense of the same amount. Spendable stays the same (the cash already left) and spending goes up.
- Balances are always worked out from entries, never stored, so they can't drift.

All of this lives in `app/src/main/java/com/jebkhata/app/domain/Ledger.kt`, with tests in `app/src/test`.

## Account and online copy

Sign-in uses Firebase Authentication (Google and email + password). The online copy lives in Firestore under `users/{uid}`, one document per row, so each change sends only what changed. The code is in `data/CloudSync.kt` (Firebase), `data/CloudCodec.kt` (format and changes, tested) and `ui/screens/AccountScreen.kt`.

- The phone's database stays the main copy. Changes are copied online in the background, and Firestore keeps them until the phone is online.
- Signing in on a phone with no entries downloads the online copy. If both have entries, the app asks which one to keep.
- Use one phone at a time. Two phones signed in to the same account don't merge their changes.
- Signing out clears the phone. Deleting the account removes the online copy too.

## Live udhaar

Two people can share one khata. Each phone keeps its own normal copy of the entries, so the balance rules don't change. The shared part lives in Firestore under `khatas/{id}` and `invites/{code}`. The code is in `domain/Live.kt` (which side sees what, alerts, texts), `data/LiveCodec.kt` (format), `data/CloudSync.kt` (Firebase) and `ui/screens/LiveScreens.kt`.

- Only the person who added an entry can change it. The other can mark it "Not correct". The rules in `firestore.rules` enforce this, and `rules-test/` tests them.
- Write offs, other friends, income and spending are never shared.
- Alerts show in the app. While the app is closed, Android lets it check about every 15 minutes at best, so a phone notification can be late. Instant ones need a server (Firebase's paid plan).
- Invite links open `web/public/index.html`, hosted free with `npx firebase-tools deploy --only hosting`. The code in the message works without it.
- After changing `firestore.rules`, publish them in the Firebase console.

### Firebase setup

1. Create a Firebase project. Turn on **Authentication** with Email/Password and Google.
2. Create a **Firestore** database and paste the rules from `firestore.rules`.
3. Add two Android apps: `com.jebkhata.app` and `com.jebkhata.app.debug`, both with the signing key's SHA-1 (`8C:8F:B6:77:D1:EF:FF:B8:11:FB:B2:17:BD:A2:17:3F:B8:15:93:32` for the included key).
4. Download `google-services.json` into `app/`.

Without `app/google-services.json` the app still builds, and the account feature is hidden.

## Build and install

You don't need Android Studio. GitHub builds the APK:

1. Push this folder to a GitHub repository.
2. The **Build APK** workflow runs the tests and builds the app. The APK is under the run's Artifacts.
3. To get a download link for your phone, push a tag: `git tag v1.0.0 && git push --tags`. The APK is then attached to a GitHub Release.
4. On the phone, open the release page, download the APK and allow "Install unknown apps" for your browser when Android asks.

With Android Studio or the Android SDK installed you can also run `./gradlew assembleRelease`.

### Signing

The repo includes a fixed signing key (`app/jebkhata-dev.keystore`, password `jebkhata`) so every build from GitHub has the same signature and a new version installs over the old one without losing data. This is fine for a personal app, but anyone with the repo can sign as you. Make your own private key and keep it out of the repo before publishing on the Play Store.

## Project layout

```
app/src/main/java/com/jebkhata/app/
  domain/   models, money and date formatting, balance rules, statement text (plain Kotlin, tested)
  data/     SQLite storage, settings, backup
  share/    statement image and PDF, WhatsApp sharing
  ui/       Compose screens, components and theme
```

Kotlin 2.0, Jetpack Compose with Material 3, min Android 8.0 (API 26).

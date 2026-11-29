# Google Play: App content answers

Answers for the App content section of Play Console, for Cunner (package `com.sequrin.cunner`,
Sequrin Technologies (Pty) Ltd). Written from the code in `android/` and `api/` on 29 November 2026.
Sections follow the order Play Console presents them. Where the form's exact wording may differ from
the wording here, the intent of the answer is what matters. Items marked FIX must be dealt with
before the first upload. Items marked CONFIRM need a check against the live form or the live service.

What the app is, in one paragraph, for anyone filling in the forms: a period tracker with an emergency
call. Cycle days, flow, symptoms, mood and notes are logged on the phone and never leave it. The app
predicts the next period and shows an estimated fertile window with a note that it is not a method of
contraception. Separately, the user can add up to five emergency contacts (name and phone number) and
their own name as the contacts should hear it. Pressing either volume button five times within three
seconds while the app is open vibrates the phone once and sends one request to Cunner's server.
Cunner's server places the calls: each contact is phoned in order, hears a short automated message
twice and is asked to press 1. The server deletes the call record two hours after it opened. There are
no accounts, no analytics, no ads, no location.

---

## 1. App access

**Question: Is all functionality in your app available without special access?**

Answer: **All functionality is available without special access.**

There is no login, no account, no paywall and no code to enter. The PIN lock and biometric unlock are
set by the user inside the app and are off on a fresh install.

Notes for the reviewer (put these in the review notes field of the release, or in the "Instructions"
box if Play asks for any):

> Cunner has no accounts. Every screen is open on a fresh install.
> The emergency call only does something once at least one emergency contact has been added under
> Settings > Emergency contacts. Add your own phone number as a contact to test it. Then, with the app
> open, press either volume button five times within three seconds. The screen does not change. The
> phone vibrates once, and within about a minute Cunner's server phones the number you added with an
> automated message. Settings > Emergency contacts also has a "Test call" button that phones the first
> contact with a test message. It is limited to one test call a day per install.
> The period reminder is off by default. Turning it on asks for the notification permission.

Code basis: `Ui.kt` (`CunnerUi`, `Onboarding`, `SettingsScreen`, `ContactsScreen`), `Trigger.kt`
(`PRESSES = 5`, `WINDOW_MS = 3_000`), `server.py` (`TESTS_PER_DAY = 1`).

---

## 2. Ads

**Question: Does your app contain ads?**

Answer: **No.**

No ad SDK is included. The dependencies are AndroidX (Compose, Activity, Lifecycle, Core, Fragment,
Security-crypto, WorkManager, Biometric), Kotlin coroutines and the Play Integrity library. The merged
manifest carries no `AD_ID` permission. See `android/app/build.gradle.kts`.

---

## 3. Content rating (IARC questionnaire)

Email address for the rating certificate: the developer account's address. CONFIRM which address is
on the Play developer account. Do not use a personal address.

**Is your app a game?** No. It is an app.

**Category.** Choose the health, fitness or medical category if the current questionnaire offers one
(CONFIRM: the category list changes from time to time). If it does not, choose "Utility, Productivity,
Communication, or Other". Do not choose "Social Networking" or "Dating".

The questions below are the standard IARC app questions. Answer each as stated.

| Question (as the questionnaire puts it, in substance) | Answer | Why |
|---|---|---|
| Does the app contain or depict violence? | No | Nothing in the app depicts violence. The emergency message says only that the person has signalled distress. |
| Does the app contain sexual material or nudity? | No | Period tracking and a fertile-window estimate are health information, not sexual content. |
| Does the app contain profanity or crude humour? | No | |
| Does the app reference or depict drugs, alcohol or tobacco? | No | |
| Does the app contain fear or horror themes? | No | |
| Does the app contain simulated gambling? | No | |
| Does the app allow users to interact or exchange content with other users (chat, forums, user-generated content)? | No | There is no user-to-user feature. The emergency call is an automated message read by Cunner's server to numbers the user typed in. Nobody can send content through the app. |
| Does the app share the user's current location with other users? | No | The app has no location permission and never reads location. |
| Does the app allow users to purchase digital goods? | No | No purchases, no billing library. |
| Does the app contain unrestricted internet access (for example a web browser)? | No | The only network calls are to Cunner's server (`Api.kt`). |
| Does the app contain Nazi symbols or similar content (asked for Germany)? | No | |
| If the health category asks: does the app provide medical or health information or advice? | Yes, information only | Cycle predictions and an estimated fertile window computed from the user's own logged dates. The app shows the fertile window with the words "not a method of contraception". It gives no medical advice and no safety advice. |
| If asked: does the app allow users to share personal information with third parties? | See note | The user's own name and the contacts' names and numbers are sent to Cunner's server only when the user triggers a call. They are not shared with other users. Answer according to the form's wording. If the question is about sharing with other users, the answer is No. |

Expected rating: the lowest tier in each region (PEGI 3, ESRB Everyone, USK 0 or similar).
This does not conflict with the 18+ target audience in section 4. The rating describes content, the
target audience describes who the app is built for.

---

## 4. Target audience and content

**Target age groups.** Select **18 and over** only.

Why: the app is a gender-based-violence initiative built for adults. The emergency call function
phones real people with a distress message and should be set up by an adult who has told their
contacts what to expect. The app is not designed for children and does not use language, graphics or
features aimed at them.

**Does your store listing, or your app, appeal to children?** No. The listing describes a period
tracker with an emergency call in plain language. The visuals are plain text on white.

**Does your app unintentionally appeal to children?** No.

Because 18+ is selected, Play does not ask the Designed for Families questions. The app must not be
enrolled in Designed for Families.

Code basis: nothing in the code checks age. The answer rests on the design and the listing, which is
what Play asks about.

---

## 5. Data safety

### Overview questions

**Does your app collect or share any of the required user data types?** **Yes.**

**Is all of the user data collected by your app encrypted in transit?** **Yes.** The app talks to
Cunner's server over HTTPS (`API_BASE` defaults to an `https://` address in `build.gradle.kts`, and
`usesCleartextTraffic` is set to `false` for that address). Debug builds pointed at a local copy of the
server allow cleartext. Release builds do not. FIX (process): make sure the Play build is a release
build with the default `apiBase`.

**Do you provide a way for users to request that their data be deleted?** **Yes.** Settings > Your
data > "Erase everything" deletes all logged days, contacts, settings, the PIN and the install
credential from the phone (`Store.eraseAll`). On the server, the call record that carries the user's
name and contacts is deleted two hours after it opened (`calls.KEEP`, `calls.purge`). After that the
server holds nothing that identifies a person. No deletion request is needed because there is nothing
left to delete. The privacy policy page should say this (see Notes at the end).

**Does your app allow users to create an account?** **No.** So no account-deletion URL is required.

**Does your app use the Advertising ID?** **No.**

**Has the app had an independent security review?** **No.** Do not tick this.

### How Play defines "collected"

Play treats data as collected when it is transmitted off the device, by the app or by a library in
it. Data that stays on the device is not collected under this definition. Data that the user sends
somewhere themselves, through a share sheet to an app they choose, is also not collected. This matters
for Cunner because the health data never leaves the phone. Play's "ephemeral processing" exception
applies only to data held in memory for the duration of a request and never written to storage.

### Data types, one by one

Each row says what the code does, then the form answer.

**Location (approximate, precise).** Not collected, not shared. The app has no location permission
and no location code. The manifest asks for `INTERNET`, `VIBRATE`, `POST_NOTIFICATIONS` and
`USE_BIOMETRIC` only. Answer: **No** for both.

**Personal info**

- *Name.* **Collected.** The user's own name, typed under "Your name, as the call will say it", and
  the names the user typed for each emergency contact. They are sent to Cunner's server only inside a
  trigger or test-call request (`Api.trigger` in `Api.kt`). The server keeps them in the call record
  for up to two hours, then deletes them (`calls.start`, `calls.purge`). The user's name is also written
  into the spoken script stored in the same record.
  Shared: **No.** The contact's name is spoken in the automated call to that contact. Placing the call
  uses a service provider acting on Sequrin's instructions, which Play does not count as sharing.
  Ephemeral: **No** (see FIX 2 below for why).
  Required or optional: **Optional.** The tracker works without any name or contacts. Only a user who
  adds contacts and triggers a call sends this data.
  Purpose: **App functionality** (placing the emergency call the user asked for).
- *Email address.* Not collected.
- *User IDs.* Not collected as a personal identifier. The install credential is covered under "Device
  or other IDs" below.
- *Address.* Not collected.
- *Phone number.* **Collected.** The emergency contacts' phone numbers, in E.164 form. Sent only
  inside a trigger or test-call request, kept in the call record for up to two hours, then deleted.
  The user's own number is never asked for. Shared: **No** (same service-provider note as for Name).
  Ephemeral: **No.** Required or optional: **Optional.** Purpose: **App functionality.**
- *Race and ethnicity, political or religious beliefs, sexual orientation, other info.* Not collected.

**Financial info** (payment info, purchase history, credit score, other). Not collected.

**Health and fitness**

- *Health info.* **Not collected.** Period days, flow, symptoms, mood and notes are written to
  `cycles.json` in the app's private storage (`Store.kt`). `allowBackup="false"` keeps the file out of
  Android backups. Nothing in the code reads this file for a network request. The predicted period date
  is only used on the phone, for the reminder notification (`Reminders.kt`). The Export button opens a
  share sheet with the JSON text and the user picks where it goes. That is a user-initiated transfer to a
  destination of the user's choice, which Play excludes from "collected". Answer: **No.**
- *Fitness info.* Not collected.

Note: Play may still show the health data policy requirements because of the Health apps declaration
(section 6). That does not change this answer. The privacy policy must still describe how health data
is handled on the device.

**Messages** (emails, SMS or MMS, other in-app messages). Not collected. The app sends no SMS and reads
none. The automated phone call is placed by Cunner's server and is not a message type under this form.

**Photos and videos.** Not collected. No media permissions, no camera, no picker.

**Audio** (voice or sound recordings, music files, other audio). Not collected. The app records nothing.
The automated call is text-to-speech generated by Cunner's server and is not recorded.

**Files and docs.** Not collected. The export is user-initiated, see Health info above.

**Calendar.** Not collected. The app draws its own month view from `cycles.json`. It never reads the
device calendar.

**Contacts.** Not collected. The app never reads the device's address book (no `READ_CONTACTS`). The
user types each emergency contact's name and number into the app. Those entries are declared under
Personal info (Name, Phone number) above, not here.

**App activity** (app interactions, in-app search history, installed apps, other user-generated content,
other actions). Not collected. There is no analytics library and no event logging to the server. The
server records counters per install (how many triggers and test calls today, and the time of the last
trigger) to enforce rate limits. Those counters are tied to the hashed install credential, not to a
person, and are declared with the install credential under "Device or other IDs".

**Web browsing.** Not collected. No WebView, no browser.

**App info and performance** (crash logs, diagnostics, other performance data). Not collected. There
is no crash-reporting library. The server logs call ids and outcomes only, never names or numbers
(`server.py` `log.info`, `calls._log`). The API's HTTP handler does not log requests
(`Handler.log_message` is a no-op).

**Device or other IDs.** **Collected.** Two things need explaining here.

1. *The install credential.* On first use the app asks Cunner's server for a per-install credential, a
   random token (`secrets.token_urlsafe(32)` in `server.py`). The app stores it in encrypted
   preferences and sends it with every trigger or test-call request. The server stores only its
   SHA-256 hash with the issue date and the rate-limit counters. It is not tied to a name, a number or
   any hardware identifier, and it is deleted from the phone by "Erase everything". It is still an
   identifier that relates to one app installation, like a Firebase installation ID, which Play lists
   as a Device or other ID. So declare it. Shared: **No.** Ephemeral: **No**, it is stored for as long
   as the install exists. Required or optional: **Required** for the emergency call (the app cannot
   trigger a call without it) and not used at all by the tracker. Play's form has one required/optional
   switch per data type. Answer **Required**, and explain in the purpose that the tracker never sends it.
   Purpose: **App functionality** and **Fraud prevention, security and compliance** (rate limits per
   install, and refusing requests from installs the server does not know).
2. *The Play Integrity token.* Before the install request and before every trigger, the app asks Google
   Play for an integrity token bound to a nonce or to the hash of the request body
   (`Api.integrityToken`). The app forwards that token to Cunner's server, which asks Google to decode
   it and checks the verdicts: the request came from the real Cunner package installed from Play, on a
   device that meets Play's integrity checks, within the last ten minutes (`integrity.py`). The decoded
   payload contains the package name, the app's signing certificate digest, the verdicts, the nonce and
   a timestamp. It contains no device identifier and no account identifier. Cunner's server does not
   store it. The Play Integrity API is a Google Play service and Google's own handling of device data
   for it is covered by Google's terms, not by this form. Nothing extra to declare for it beyond the
   install credential above.

### Summary table for the form

| Data type | Collected | Shared | Ephemeral | Required / optional | Purpose |
|---|---|---|---|---|---|
| Name | Yes | No | No | Optional | App functionality |
| Phone number | Yes | No | No | Optional | App functionality |
| Device or other IDs | Yes | No | No | Required | App functionality. Fraud prevention, security and compliance |
| Every other type | No | No | | | |

Encryption in transit: Yes. Deletion mechanism: Yes. Account creation: No. Advertising ID: No.
Independent security review: No.

### Service provider note

The automated call reaches the contact's phone through a voice service that acts on Sequrin's
instructions to place the call. Play's rules treat a service provider processing data on the
developer's behalf as part of the developer's own collection, not as a third party the data is
"shared" with. That is why "Shared" is No throughout. Keep the privacy policy consistent with this:
say that a service provider places the call on Sequrin's behalf, without naming it.

---

## 6. Other declarations

### Government apps

**Is your app developed by or on behalf of a government?** **No.**

### Financial features

**Does your app provide any financial features?** **No. My app doesn't provide any financial
features.** No payments, loans, banking, crypto or insurance.

### Health apps

**Does your app have any health features?** **Yes.**

Features to select (CONFIRM against the live list, the labels change):

- The reproductive or menstrual health feature, or the closest match (the questionnaire may call it
  "Reproductive health", "Menstrual tracking" or group it under "Health and wellness"). This is the
  tracker: period logging, cycle predictions, estimated fertile window.
- If the list has an item for emergency, crisis or safety features, select it as well and describe the
  emergency call exactly: "The user can add up to five emergency contacts. Pressing a volume button
  five times while the app is open sends one request to Cunner's server, which phones those contacts
  with an automated message saying the user has signalled distress. No location is collected or sent.
  The app does not give safety advice." If no such item exists, the emergency call needs no health
  declaration and is covered by the data safety answers.

Do not select: medical device, clinical decision support, health insurance, health research or
human-subjects research, medication management, diet or nutrition, sleep, activity or fitness
tracking. The app does none of these.

If the declaration asks whether the app handles health data under Play's Health apps policy: **Yes,
on the device only.** State that health data is stored locally, excluded from backups, never
transmitted and erasable by the user. If it asks whether the app sells health data or uses it for
advertising: **No.**

Play's Health apps policy requires a privacy policy that covers health data. See Notes.

### News apps

**Is your app a news app?** **No.**

---

## 7. Permissions and declaration forms

The Play Console permissions section reads the merged manifest of the uploaded bundle. For Cunner the
merged permissions are:

| Permission | Source | Type | Play declaration needed |
|---|---|---|---|
| `INTERNET` | app manifest | normal | No |
| `VIBRATE` | app manifest | normal | No |
| `POST_NOTIFICATIONS` | app manifest | runtime, asked only when the user turns the period reminder on | No. It is not in Play's list of sensitive permissions. |
| `USE_BIOMETRIC` | app manifest (biometric unlock) | normal | No |
| `USE_FINGERPRINT` | androidx.biometric library | normal, legacy | No |
| `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` | androidx.work (WorkManager) | normal | No. `FOREGROUND_SERVICE` without a `foregroundServiceType` does not trigger the foreground-service declaration form. |
| `com.sequrin.cunner.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX core | app-defined signature permission | No |

No `SEND_SMS`, `CALL_PHONE`, `READ_CALL_LOG`, `READ_CONTACTS`, location, camera, microphone, storage,
`QUERY_ALL_PACKAGES`, `SCHEDULE_EXACT_ALARM`, `MANAGE_EXTERNAL_STORAGE` or accessibility service. No
`foregroundServiceType` on any service. No VPN service.

Expected result: **no permission declaration forms should appear** in App content. If one does appear
after upload (for example "Foreground service permissions" or "Photo and video permissions"), the
merged manifest of that bundle has changed and must be inspected before answering anything. The
quickest check is `grep uses-permission` on
`android/app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml`
after a release build.

The biometric unlock does not change the data safety answers. `BiometricPrompt` is handled by the
operating system. The app receives a success callback only. No biometric data reaches the app or the
server.

---

## Things in the code or copy that must be fixed or decided before submission

**FIX 1. In-app wording on retention does not match the server.** `SettingsScreen` in `Ui.kt` says:
"Your contacts are sent to Cunner's server only when you trigger a call, and are deleted once the
calls end." `calls.purge` deletes the call record two hours after it opened, whether or not the calls
have ended (`KEEP = timedelta(hours=2)`). Nothing deletes it earlier. Either change the copy to "and
are deleted within two hours" or change the server to delete the record as soon as the calls end, and
then keep the two-hour purge as the backstop. The store listing, data safety answers and privacy policy
all say two hours, so the copy is the simpler fix.

**FIX 2. "Ephemeral processing" cannot be ticked for Name and Phone number as the server stands.**
Play's definition requires the data to be held in memory only and dropped once the request is served.
`calls.start` writes the contacts and the spoken script (which includes the user's name) into the
SQLite store on disk and they stay there for up to two hours. The answer in section 5 is therefore
"Ephemeral: No", with the two-hour retention stated in the privacy policy. If the user wants to answer
Yes, the call engine would have to keep in-flight call records in memory only, which is a design change
and not a listing matter. Recommended: answer No and keep the honest two-hour statement.

**FIX 3. Play Integrity must be on at both ends for the Play build.** `PLAN.md` records that the app and
the server currently run with integrity checks off (`-Pintegrity=off`, `INTEGRITY_MODE=off`). The data
safety text and the privacy policy describe Play Integrity as a working check. Before the first Play
upload: build the release without `-Pintegrity=off` (the default is on), link the Play app to a Google
Cloud project for the Play Integrity API, and switch the server to `INTEGRITY_MODE=google`. Until that
is done the integrity statements describe the design, not the live service.

**FIX 4. Privacy policy page must exist and be linked.** Play requires a privacy policy URL for any app
that declares collected data and for any app under the Health apps policy. `PLAN.md` puts it on
sequrin.com. It must say, in plain words:

- Cycle data stays on the phone and is never transmitted.
- The user's name and the contacts' names and numbers are sent to Cunner's server only when the user
  triggers a call or a test call. They are used to place the calls and deleted within two hours.
- A per-install credential is stored hashed, with rate-limit counters.
- A Play Integrity token is checked and not stored.
- No location, no analytics, no ads, no accounts.
- The user can erase everything in Settings.

Contact address: support@sequrin.com (confirmed by the owner). If another address is needed instead,
use support@sequrin.com and CONFIRM that mailbox exists and is read.

**CONFIRM 5. Edge access logs.** The API process itself logs no request lines and no IP addresses.
Whether anything in front of it keeps access logs with client IP addresses is an infrastructure
question. If it does and those logs are retained, Play does not require declaring IP addresses used
only to serve the request, but the privacy policy should mention that connection logs may be kept
briefly by the hosting layer. Check before publishing the policy.

**CONFIRM 6. Status endpoint.** `server.py` exposes `GET /trigger/{id}` with an `X-Install-Token`
header, returning the status of the install's last call and which contact confirmed. The app never
calls it (`Api.kt` has three calls: nonce, install, trigger). It changes no data safety answer. If it
stays, note that it returns nothing to anyone who does not hold the install credential. If it is not
going to be used, removing it keeps the listing's "three requests" description exact.

**Note 7. Content rating vs target audience.** The expected content rating is the lowest tier, while
the target audience is 18+. Play allows this. Do not raise the content rating to match the audience,
and do not lower the target audience to match the rating.

**Note 8. Copy that is already right.** The onboarding, settings and contacts screens say what the
app does and does not do (no location, no messages, vibration only, screen unchanged, two rounds of
calls, one test a day). The fertile-window line says it is not a method of contraception. The data
safety answers above match those screens, apart from FIX 1.

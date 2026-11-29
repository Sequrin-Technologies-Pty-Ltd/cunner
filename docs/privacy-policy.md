# Cunner privacy policy

Published at https://sequrin.com/cunner/privacy. Last updated 29 November 2026.

Cunner is a period tracker for Android with one extra function: pressing a volume button five times while the app is open makes Cunner's server phone the emergency contacts you chose and tell them you have signalled distress. This policy says what the app and the server hold, for how long, and who else sees it.

## Who is responsible

Sequrin Technologies (Pty) Ltd, South Africa, is the responsible party under the Protection of Personal Information Act (POPIA). Contact: sbusiso@mdingi.co.za.

## What stays on your phone

The following is stored only on your phone, in the app's private storage, and is never sent to Sequrin or anyone else.

- Cycle logs: period days, flow, symptoms, mood and notes.
- Settings: the name your contacts should hear, whether reminders are on, whether the app lock is on.
- The app lock PIN, kept as a salted hash. If you use fingerprint or face unlock, the check is done by your phone. Cunner stores only a setting that says it is on.
- Your emergency contacts: up to five names and phone numbers you typed in.

The app is excluded from Android backups, so none of this is copied to Google or to a new phone. The optional reminder is worked out on the phone from your own logs.

## What reaches Sequrin's server, and when

Cunner's server receives data in three cases only.

1. When the app is first used, it asks the server for an install credential. The server receives a Play Integrity token from your phone, which it passes to Google to confirm the request comes from a genuine copy of Cunner installed from Google Play. It then issues a random credential, which the app stores encrypted on the phone.
2. When you trigger the emergency call, the app sends one request: the install credential, a Play Integrity token, the name you chose to be heard, and the names and numbers of your emergency contacts in calling order.
3. When you press the test call button, the app sends the same request with only your first contact, marked as a test.

Nothing else is sent. There is no sign-in, no sync and no background reporting.

## What the server keeps, and for how long

- The call record: the contacts' names and numbers, the words the call reads, and the outcome of each attempt. It is deleted two hours after the trigger opened, whether or not anyone answered.
- Per install: a hash of the credential, the date it was issued, counters of triggers and test calls, the time of the last trigger and the id of the last call. This record holds no name, number or device identifier.
- A daily total of triggers across all installs, kept seven days.
- Server logs: call ids, the number of contacts, the result of each step, and the reason a request was refused. Never names, numbers or request addresses. The web server's own access log is switched off.

## Who else receives data

- The telephone network used to place the calls receives the contacts' phone numbers and the spoken message, as with any phone call.
- Google receives the Play Integrity token when the server checks it. Google's handling of it is covered by Google's own terms.

Sequrin sells nothing and shares nothing beyond this.

## What is never collected

Location. Your phone's contact list. Device identifiers such as the IMEI or advertising id. Usage analytics or crash reports. Cunner has no advertising and no third-party analytics or tracking code. The only libraries in the app are AndroidX, WorkManager, security-crypto and Play Integrity.

## Your emergency contacts

The people you list are phoned on your instruction and nobody else's. Their name and number are entered by you, stay on your phone, and reach the server only inside a trigger or a test call. Each call says who it is for and asks them to press 1. A contact who does not want to be called can ask you to remove them, or write to sbusiso@mdingi.co.za.

## Your rights under POPIA

You may ask what personal information Sequrin holds about you, ask for it to be corrected or deleted, object to processing, and complain to the Information Regulator of South Africa (inforeg.justice.gov.za). In most cases Sequrin holds nothing about you. Write to sbusiso@mdingi.co.za.

## Deleting your data

Open Settings in the app and choose Erase everything. This deletes the cycle logs, settings, PIN, contacts and the install credential from the phone. Uninstalling the app does the same. On the server, any call record is deleted within two hours of the trigger. The remaining install record identifies nobody.

The Export button in Settings shares your cycle logs as a JSON file through the app you pick. Where it goes after that is up to you.

## Children

Cunner is not intended for anyone under 18.

## Changes

If this policy changes, the new version is published at the address above with a new date.

## Contact

Sequrin Technologies (Pty) Ltd, South Africa. sbusiso@mdingi.co.za.

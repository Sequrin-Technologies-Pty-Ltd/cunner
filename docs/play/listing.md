# Cunner: Google Play store listing

Draft for the first Play Console submission. Every field below is written to be pasted as is. Character counts are of the text inside the code fences. Facts are taken from `android/` and `api/` at the time of writing. If the app changes, change this file.

Decisions this text follows: the listing says plainly that Cunner is a period tracker and that it has an emergency call. It does not claim to prevent violence, give safety advice or mention location, because the app does not collect location.

## App name

Limit 30 characters. Count: 22.

```
Cunner: Period Tracker
```

## Short description

Limit 80 characters. Count: 79.

```
Period tracker with an emergency call. Five volume presses phone your contacts.
```

## Full description

Limit 4000 characters. Count: 3226.

```
Cunner (said "SA-na") is a period tracker with one extra function, an emergency call. This listing describes both plainly.

The tracker

Tap the days of your period on the calendar. For each day you can log flow (light, medium or heavy), symptoms from a fixed list, a mood and a note. The Today screen shows the day of your cycle and when the next period is expected. The calendar marks logged days, period days and predicted period days. The History screen lists your past periods, the length of each cycle and your average cycle and period length. Predictions use your last six cycles. On the days of your estimated fertile window the Today screen says so. It is an estimate from averages, not a method of contraception.

You can turn on one reminder, a notification two days before the predicted period. It is computed on the phone. You can lock the app with a PIN, with fingerprint or face unlock as an option.

The emergency call

Under Settings you can add up to five emergency contacts, each with a name and phone number, in calling order. While Cunner is open, pressing either volume button five times within three seconds sends one request to Cunner's server. The screen does not change. The phone vibrates once. Cunner's server then phones your contacts in order. Each contact hears a short automated message: that this is a call from Cunner, for you by name, and that you have signalled you are in distress. The message is read twice. The contact presses 1 to confirm. If nobody confirms, the list is called a second time, then the calls stop. If the phone has no connection, the request is held and sent when a connection returns.

A test call button phones your first contact once a day with a test message, so you both know what the call sounds like.

What the emergency call does not do. It does not send your location. The app does not collect location at all. It does not send messages or SMS. It does not call emergency services. It does not record audio. It passes one signal to the people you chose and does nothing else. What happens next is between you and them. Without a saved contact, the volume buttons do nothing.

Your data

Cycle data is kept in a file on your phone. It is excluded from Android backups and is never sent anywhere. Your emergency contacts and your name are kept on your phone. They are sent to Cunner's server only inside an emergency or test request, used to place the calls, and deleted with the call record two hours after the calls open. Each request carries a Google Play Integrity token so the server can check it comes from a genuine copy of the app. The server keeps one hashed credential per install, the date it was issued and counters. It does not store names, numbers or device identifiers. There are no accounts, no analytics, no ads and no third-party tracking. You can export your cycle data as a JSON file or erase everything from Settings.

Permissions: Internet (the emergency request), Vibrate (the confirmation), Notifications (the optional reminder). Nothing else.

Who makes it

Cunner is made by Sequrin Technologies (Pty) Ltd, South Africa, as a gender-based-violence initiative. The source code is public at github.com/Sequrin-Technologies-Pty-Ltd/cunner.
```

## Category

Application. Category: Health & Fitness.

## Tags

Play Console offers a fixed list of up to five tags. Pick the closest matches to these, in this order of preference:

1. Period tracker
2. Women's health
3. Health tracker
4. Personal safety
5. Health

Check the Console list when submitting. The exact tag names change and some of these may not exist.

## Contact details

All three are placeholders until confirmed.

- Email: `support@sequrin.com` (needs confirmation that the mailbox exists and is read). Do not use the founder's personal address on the listing.
- Website: `https://sequrin.com` (confirm the Cunner page URL once it exists).
- Phone: leave blank. Play does not require it.
- Privacy policy URL: `https://sequrin.com/cunner/privacy` (placeholder, the page does not exist yet). Required before the listing can be published.

## Release notes, version 1.0

Limit 500 characters. Count: 492.

```
First release. Period calendar with a daily log of flow, symptoms, mood and notes. Average cycle and period length, next period prediction and an estimated fertile window. Optional reminder two days before the predicted period. PIN lock with optional fingerprint or face unlock. Export and erase. Emergency call: up to five contacts phoned in order when either volume button is pressed five times within three seconds while the app is open. One test call a day. Cycle data stays on the phone.
```

## Not in this file

- Data safety form answers (separate document).
- Privacy policy text (separate document, published on sequrin.com).
- Graphics: app icon 512 x 512, feature graphic 1024 x 500, phone screenshots (see `screenshots.md`).

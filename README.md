# Cunner

Cunner (said "SA-na") is a period tracker for Android with one extra function. Pressing the volume
button five times while the app is open phones the emergency contacts the person has chosen and tells
them, in a short automated call, that the person has signalled they are in distress. Nothing on the
screen changes; the phone vibrates once in a set pattern to confirm. That is all it does: no location,
no messages, no follow-up. What happens next is between the person and the people they chose.

It is a Sequrin Technologies app, built as a gender-based-violence initiative, and it is honest about
what it is: the store listing and the permissions say exactly this. Once installed, it is simply another
app on the phone.

## Parts

| Directory | What |
|---|---|
| `android/` | The app: Kotlin and Jetpack Compose. The tracker, the contacts screen, the trigger. (Coming next.) |
| `api/` | The server: receives a trigger and places the calls through a voice line. Python, standard library. |
| `docs/` | Store listing text, data-safety answers, privacy policy. |

## How a trigger works

1. The app sends one request: an install credential, a Play Integrity token bound to the request, the
   person's name as the contacts should hear it, and up to five contacts in calling order.
2. The server checks the credential and the integrity token, applies the rate limits, and starts calling.
3. Each contact is phoned in turn. The call reads the alert twice and asks them to press 1. A key press
   ends the calls; no answer or no key moves on to the next contact, twice round the list at most.
4. The call record is deleted two hours after it opened. The server never stores a contact list: the
   contacts travel with the trigger and nowhere else.

What the call says:

> This is an automated call from Cunner, for {name}, who has signalled that they are in distress.
> Press 1 to confirm you have this message. If you do not, Cunner will call the next person.

## Data

- Cycle data stays on the phone, in the app's own database, excluded from backups. It is never sent anywhere.
- Emergency contacts stay on the phone. They are sent to the server only inside a trigger, used to
  place the calls, and deleted with the call record.
- The server keeps, per install, a hashed credential, the date it was issued and counters. No names, no
  numbers, no device identifiers.
- Logs carry call ids and outcomes, never numbers or names.

## Running the API

```
cd api
python3 -m unittest tests.test_api        # the engine, the limits and the integrity checks
python3 -m cunner.server                  # needs the settings below
```

Settings: `VOICE_API_BASE`, `VOICE_ACCOUNT`, `VOICE_TOKEN`, `VOICE_FROM` (the line's number) and
`PUBLIC_URL` for the calls (any Twilio-compatible voice API works; Sequrin's own bridge answers the same
requests); `INTEGRITY_MODE` (`google` with `INTEGRITY_SERVICE_ACCOUNT`, or `off` for development);
`DB_PATH`; `SPOKEN_NAME`, how the voice should spell Cunner to say it right (default `Sanna`).

`api/provision.sh` installs the service on an Ubuntu host as a systemd unit; `api/deploy.sh` runs it on
Sequrin's VM through Azure Run Command, reading the private settings from a git-ignored `.deploy.env`.

## Licence

MIT. See `LICENSE`.

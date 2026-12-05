# Privacy rules (non-negotiable)

1. Only process apps the user has allowed. Default is none.
2. Drop any notification containing OTP / verification code / password / CVV / PIN keywords before anything is stored.
3. Mask long reference, card and phone numbers before storing, keeping the last 4 characters. Rows captured by the Milestone 1 build stay unmasked until the 24 h cleanup removes them.
4. Store raw text only briefly (24 h); keep the structured record.
5. Records are never sent over the network. Notification text is sent only by Smart reading. The INTERNET permission exists only for Gemini chat, Smart reading and Resend email.
   - The APK carries Gemini and Groq keys from the gitignored `secrets.properties`, so anyone with the APK could extract them. Use keys that can be replaced, and don't publish the APK. The app's screens say "Memora AI", and the privacy text and Smart reading switch say the data goes to cloud AI services from Google and Groq.
   - With "Use Second Brain in chat" on (the default), notes that help with a question are sent with it, up to 25 short masked lines. A general question sends only notes that match it. Notes containing codes or passwords are never sent. See `BrainContext`.
   - Chats are saved on the phone, masked, up to 500 turns, until the user deletes them. Errors and messages with codes or passwords are not saved. A personal question can also send up to 6 earlier turns that help with it. See `ChatMemory`.
   - Chat tries Groq first, then Gemini. Smart reading tries Gemini first, then Groq. See `AiRouter`, which records why.
   - Smart reading is on by default in builds with a key, and has a switch in AI and email. Nothing is sent until the user allows an app. It sends the masked sender and message from allowed apps to Google's Gemini API, where free-tier data may be used to improve Google's products. Codes, passwords, muted people, apps not allowed and bank or payment messages are never sent. Gemini's reply can only suggest a note, a reminder or a to-do. Reminders and to-dos still ask first, and it never affects money.
   - Record questions, chat commands and built-in answers run on the phone and are sent nowhere.
   - Other questions go to Google's Gemini API over HTTPS. Free-tier data may be used to improve Google's products.
   - Monthly category totals are added only if the user turns on "Share my monthly totals". They name no merchants.
   - The weekly email goes through Resend and holds totals and a reminder count, with no merchants or messages.
   - Keys are stored in private app settings, not encrypted, and never in code or Git. Anyone with a key can use its quota.
7. Second Brain keeps a short, masked first sentence of useful messages until the user deletes it. This is a deliberate exception to rule 4.
6. No API keys in code or Git. Use local, gitignored config.

## Only useful messages are kept
- A message with no money and no date is read in memory and discarded. Only the time an allowed app last posted is recorded.
- SMS and chat apps need bank-style words before anything counts as money.
- Sorting uses word rules, so a personal message that happens to use useful words could still be kept.

## Chat apps and people
- WhatsApp, Telegram and Instagram are read only if the user turns them on, like any other app.
- Chats never create money records, because a friend's "I paid 500" isn't the user's expense. A real bank alert still counts.
- A chat or personal SMS with a date or a request makes an unconfirmed reminder or to-do, stored until the user answers the popup. One with useful words, like a delivery or an exam, is also kept as a short masked note in Second Brain, at the user's request. The message's masked text stays in `raw_event` for up to 24 h. Other chats are read in memory and discarded.
- Star: messages of 12 characters or more from that person are kept as short lines in Second Brain until deleted. This is the user's choice, per person. Codes and passwords are still dropped first.
- Mute: Memora skips that person's messages after the privacy check. Only the bell page's line remains.
- Matching uses the name in the notification title, so it can miss a renamed contact or match a group with that name in it.
- Star and mute apply only to chat and SMS apps, so a name can't hide a payment alert.

## Notifications-read list (the bell)
- One line per notification from an allowed app: app, masked sender or title, what happened, what it became, and when. A message with nothing useful leaves no text here. The saved line stays for up to 7 days, even if the note itself is deleted sooner.
- The sender is blank for anything blocked as sensitive. Apps that aren't allowed are never listed.
- Deleted after 7 days, and by "Delete my data".

## App lock
Off by default. When on, Memora asks for a fingerprint, or the phone's PIN, when opened and again after more than a minute away. Turning it on or off needs the fingerprint too. It also hides the app in recent apps and blocks screenshots. It guards the screens only. Encrypted storage, below, is separate and doesn't depend on it. It needs a screen lock on the phone, and if that lock is later removed, the app stops asking so the user isn't locked out.

## Bank alerts with a safety warning
Banks end alerts with lines like "Never share your OTP/PIN". That warns about a code and doesn't hold one, so dropping the whole message lost real payments. A message is kept only if all of this is true:
- Removing the warning leaves no sensitive word.
- The warning has no run of 3 or more digits, which could be a real code.
- What's left reads as a finished payment.

The warning is removed before anything is saved. Any other message with one of these words is still dropped whole, including a real OTP that mentions a payment. It can't go to the AI services either.

## Questions about finished reminders
When a message suggests a reminder or to-do is done, Memora saves the question, a short masked line such as "₹500 sent to Rahul", and the app it came from, beside that reminder or to-do. They stay on the phone in the encrypted database, are worked out by word rules with no AI, and are removed when you answer.

## Encrypted storage
Everything in the database is encrypted with SQLCipher (AES-256): records, reminders, to-dos, notes, chats, the notifications-read list and the demo data. Settings → Privacy says "Encrypted on this phone", and that's read from the file itself, so it can't claim encryption that didn't happen.

- **The key:** 32 random bytes per install, sealed by a key that Android Keystore holds and never releases. It doesn't need a fingerprint, because Memora saves notifications in the background while the phone is locked.
- **Updating from an older version:** Memora writes an encrypted copy, reopens it with the key, compares its version and row counts with the original, and swaps it in. The plain file is deleted once the encrypted one has opened. If any step fails, Memora keeps using the plain file and tries again at the next start. A failure never deletes an encrypted file or replaces a saved key.
- **What this protects against:** a copy of the database file being read somewhere else, for example from a rooted phone.
- **What it doesn't protect against:** someone using the unlocked app (that's what App lock is for), or code running as Memora on a rooted phone, which can ask Keystore to unseal the key.
- **Not encrypted:** balance, budget and settings, including any AI key the user types. These live in private app settings. Anything sent to the AI services or by email leaves as described above.
- **A deleted plain file:** flash storage can't promise its bytes are wiped straight away, though the phone's own storage encryption still covers them.
- **Moving phones:** the key can't leave the phone and backups are off, so the encrypted database can't be restored elsewhere. CSV export still works.

## Automatic reminders
Off by default. When on, a clear date from a non-chat app is set without asking, and the popup offers Undo. Chats and unclear dates still ask.

## Also
- `allowBackup=false`, so Android cloud backup never copies the database.
- Notification access is a system permission the user grants in Android settings; Memora can only open that screen.
- Android 15 and later may hide some one-time-code notification content from listeners, and we drop those anyway. If it ever hides a bank alert, the bell page says so.
- Memora asks to be left out of battery saving, because Android stopping it is how messages get missed. This uses Android's own question, and you can say no.

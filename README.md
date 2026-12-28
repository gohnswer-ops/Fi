# Insta Finder

Android app that finds Instagram accounts by **location + keywords** (bio, username, category, recent posts),
filters them, optionally scores them with AI, and keeps them in a simple lead list. Free — no paid APIs.

## What it does
- **Searches** you save and re-run: niche keywords, locations, "username contains" words (e.g. `fit` → @fitwithsara).
- **Sources:** Instagram search and web search (DuckDuckGo + Bing) with no login; location pages, hashtags and
  "accounts my perfect examples follow" with a spare-account login.
- **Filters:** bio any/all/none words, category, post keywords, location match, follower range, min posts,
  posted within N days, private/verified/business, has link, has email/phone, **gender (estimate)**.
- **How many results:** stops when it has the number you asked for (and never checks more than your max per run).
- **AI judge (optional):** free Gemini key — describe the perfect account, it scores each one 0–10 and helps guess gender.
- **Results:** New / Saved / Contacted / Skipped tabs, gender chips, open in Instagram, copy, export CSV, share.
- Runs in the background with a progress notification; searches can run automatically every 6h / 12h / daily.
- Profiles are cached for 14 days so re-running with different filters costs no extra Instagram requests.

## Limits
Public accounts only. No stories, no auto-follow/DM. Instagram rate-limits heavy use — keep it to ~100–300
profile checks a day and use a spare account for the login, never your main one.

## Download
Every push to `main` builds an APK at **[Releases → latest](https://github.com/mnameerturk/insta-finder/releases/latest)**.
`signing/instafinder.jks` is a fixed key so each new build installs over the previous one.

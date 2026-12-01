# ADR-0004: Lyrics providers ship off until verified; lyrics are cached locally with expiry

Status: Accepted (2026-12-01)

## Context
Sub-project 4 adds lyrics from six third-party providers (LRCLIB, YouTube Music, KuGou, BetterLyrics, SimpMusic, YouLy+). The development sandbox cannot reach any of them, so no provider has been exercised against real responses. Lyrics are copyrighted text, and the app caches them for offline use. The foundation provider policy classifies LRCLIB, BetterLyrics and SimpMusic as Tier 1 (on by default).

## Decision
- A provider ships ON by default only when its vetting record is complete and its parser has been checked against real, captured responses. In the first build only LRCLIB and YouTube Music are on; BetterLyrics, SimpMusic, YouLy+ and KuGou are off until their fixtures exist.
- Providers are queried sequentially (not in parallel), so a track's metadata goes only to the providers actually needed.
- Lyrics are cached on the device only, expire after 90 days, can be cleared, and never leave the device except in the provider request (no backups, logs, crash reports or repo fixtures). A "lyrics licensing review" is a release gate before the public beta.
- User-supplied lyrics live in a separate table that cache clearing does not touch.

## Rationale
Shipping unverified parsers and third-party endpoints on by default risks wrong or empty lyrics and sends listening metadata to servers whose behaviour is unknown. Sequential querying trades a little latency for less data sent. The cache is a required feature (offline lyrics) and the legal position is a human decision, so it is gated rather than assumed.

## Consequences
- Enabling the other four providers needs a maintainer-run fixture capture and a parser check, plus vetting records, before they are switched on by default.
- Users can enable any provider manually in Settings; the app discloses what is sent.
- The licensing review may force changes to caching (shorter expiry, no cache for some providers, or removal) before the beta.

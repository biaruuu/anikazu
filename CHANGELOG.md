# Changelog

## 1.1.0-Beta

### Added
- **Built-in streaming sources.** No extension, no server and no links needed. They are scraped by the app itself
  and ported from the open source [Anivexa API](https://github.com/walterwhite-69/Anivexa-API):
  - AnimeDunya (Sub, HLS with subtitles)
  - AnimeGG (Sub and Dub)
  - AnimeHeaven (Sub)
- Titles are matched using AniList / MyAnimeList ids and an episode count check, so the right season is picked.
  If a source doesn't have the title, Awery moves on to the next one automatically.
- The player now sends the headers that a server asks for (Referer and so on). They were ignored before, which made many streams fail with 403.
- Subtitles in `.srt` and `.ass` format, `.vtt` was the only one before.

### Changed
- Dark theme is on by default.
- Monochrome is the default color palette. Material You is now opt-in.
  Existing installs are reset to these defaults once on the first launch. Change them in Settings > Theme.
- Aniyomi extensions keep working as before, but they are listed after the built-in sources.

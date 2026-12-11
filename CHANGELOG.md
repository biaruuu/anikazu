# Changelog

## 1.18.38

- Caption size and style: the list under the preview now scrolls, so the dark box switch, the opacity slider and everything below can be reached. The preview stays on screen while you scroll

## 1.18.37

- Caption timing is now applied every time: the subtitle download retries (it used to fall back to the original timing after one slow answer), ASS subtitles are shifted too, the original file is kept on the phone, and a timing change made in Settings reloads the captions of the video that is open
- New slider "Dark box opacity" in the caption style settings, with the preview changing while you move it

## 1.18.36

- Player in portrait: the video now fills the whole width right under the status bar. The empty bands on both sides (and the extra gap on top) came from the screen-edge swipe zones being counted as space; they are only used in fullscreen now

## 1.18.35

- Player: back 10 and forward 10 second buttons around play on the small video. Fullscreen keeps the previous and next buttons as before

## 1.18.34

- The video player is back to the original look and controls. The 1.18.32 player restyle (lock button, 10 second buttons, bottom label row) is removed

## 1.18.33

- Watch page: title, series name and side margins follow the screen size and line up with the rest of the app

## 1.18.32

- Player revamp: new controls with a lock button, back and forward 10 seconds, a clock with battery, and a bottom row for Version (Sub or Dub), Captions, Episodes and Quality. Sizes follow the screen

## 1.18.31

- Settings search: a search bar on the main Settings screen finds any setting by name or description, and a tap opens the screen it lives in (written in Kotlin)

## 1.18.30

- Details page: the More Like This grid is now its own Kotlin adapter (SimilarGridAdapter), with rounder cards and poster sizes that follow the screen

## 1.18.29

- Details page: hero height, side margins and text padding now follow the screen size and line up with the Home rows

## 1.18.28

- Home rows rewritten in Kotlin; row titles, spacing and side margins now follow the screen size (phone, large phone, tablet) and the hero banner lines up with the rows

## 1.18.27

- Home revamp, first step: the anime card row is rewritten in Kotlin. Cards now size to the screen (smaller on small phones, larger on big phones and tablets), with rounder corners and cleaner title text

## 1.18.26

- Extensions are turned off: Aniyomi and JS extensions are no longer loaded at all, so the app starts faster and there is nothing to fail. Everything comes from AniList, TMDB, Kitsu and the built-in servers

## 1.18.25

- New C++ core (cpp-core). Caption timing now shifts subtitle files natively, faster on long files; if the library can't load the app uses the same Java code as before

## 1.18.24

- No more "Failed to load extensions" popup at every launch; broken extensions are only written to the log
- Sharper posters: cards use the extra large cover first, and the home and details hero images load at a higher resolution

## 1.18.23

- The Quality menu is now a sheet that scrolls, opens fully in landscape and takes its colours from the app theme, so it matches the blue and the pink theme
- Fixed an episode jumping to the next one: a server stream that ends at once (a broken or placeholder file) no longer starts the next episode, the next server is tried instead

## 1.18.22

- Trebuchet MS added to the caption fonts
- Quality menu redesigned: Highest Available, Moderate (up to 720p), Data Saver (up to 480p) and Advanced, which lists Auto plus every resolution the stream or the other servers offer
- Captions are downloaded to the phone before the video starts, so they are ready right away and never wait on the network while you watch
- New Caption timing setting (Caption size and style) to show captions up to 2 seconds earlier or later when a server's subtitles are out of sync
- Fixed No dark box on older Android versions

## 1.18.21

- Caption font picker in Settings > Player > Caption size and style, with every font shown in its own look: Roboto, Roboto Condensed, Noto Serif, Inter, Poppins, Fira Sans, Montserrat, Open Sans, Lato, Nunito, Source Sans 3, Rubik, Work Sans, Atkinson Hyperlegible, Comic Neue, Lora, Roboto Mono, JetBrains Mono, Casual and Cursive. The fonts that ship in the app are open licence fonts (SIL OFL). Trebuchet MS is a licensed Microsoft font and cannot be included
- The chosen caption size, style, font and box setting are applied again whenever the player opens or comes back to the screen

## 1.18.20

- New Settings > Player > Caption size and style screen with a live preview: pick the text size (very small to very large), the caption style (white on black, black on white, yellow on black, yellow on blue) and a No dark box option that draws an outline instead of the box
- Captions follow your phone's own caption settings by default; if your phone has captions off, white text on a black box at medium size is used
- Removed the Classic subtitle style switch
- When you turn captions off on a server, the app remembers it for that server (for hard subbed servers that have the text in the picture), and picking a caption again turns them back on

## 1.18.19

- No more double captions on AnimePahe: its video already has the captions in the picture, so the app now draws none of its own on AnimePahe and other hard subbed servers
- On every other server the captions sit a little lower, where AnimePahe's own captions are, and are a little larger to match their size

## 1.18.18

- Captions look the same on every server: white text on a black box, regular weight, one standard size, always at the bottom. Sizes, colours and positions set inside the subtitle files are ignored, so no server shows huge captions any more
- Fixed the home screen "Parser has crashed! Server is down!": when AniList answers with an error page or "Too Many Requests", the request is retried up to four times before the error is shown

## 1.18.17

- New Anikazu logo: the blue A is now the launcher icon, the splash logo, the TV banner and the hero logo, white and cyan on a blue gradient
- The code package is now com.biaruuu.anikazu instead of com.mrboomdev.awery, so errors and crash logs read Anikazu
- AniList "Too Many Requests" no longer breaks a screen: the request is retried a few times with a short wait

## 1.18.16

- Dub | Sub now also uses Kitsu: its streaming links list the dub and subtitle languages of each service, so anime with an English dub that the community list is missing are labelled Dub | Sub on the home cards, the hero and the details page

## 1.18.15

- More Details now carries the same kind of information as Crunchyroll's page, all from AniList: release season and year, studio, source, format and episode length, status, next episode date, score, the full genre list and the original manga

## 1.18.14

- Fixed title artwork (TMDB logos) not showing on cards: cards on screen could wait behind the background warm up. Now a visible card always gets its own lookup right away, and the warm up only fills in the rest with fewer, lighter requests

## 1.18.13

- The new blue logo now shows in the top corner of the home hero (it was still the old mascot there)

## 1.18.12

- Title artwork (TMDB logos) now loads on its own when the app opens: every list and the hero are looked up in the background as soon as they arrive, and the pictures are downloaded ahead of time, so cards already have their logo when you reach them
- Logos are remembered between sessions, so on the next launch the cards show them instantly
- The same title is looked up only once, and cards that are on screen are served before the background warm up
- Removed the Share my list button from the Library; the summary line stays

## 1.18.11

- New app logo: the blue play-wave logo is now the launcher icon, the splash screen logo and the TV banner, on a dark navy background that matches dark mode
- Splash screen background is dark navy instead of black or purple, so the logo sits on the same colour as the icon

## 1.18.10

- Captions now stay fixed in one place; tapping the player no longer moves them up and down
- Fixed doubled captions: when you pick a subtitle and the stream carries its own captions, only the one you picked is shown

## 1.18.9

- Cards no longer draw the title over the poster when there is no TMDB title artwork, since the title is already shown under the card
- The bookmark on posters that are in your library is now a small round badge in the corner, so it stays balanced; the My List button on the details page keeps its size when it changes to In My List
- Library screen: a summary line (titles and lists) and each list shows how many titles it holds
- New Share my list button: makes a 9:16 picture of your library (counts, a poster collage, Anikazu footer) ready for Instagram or Facebook stories, or save it to Pictures/Anikazu

## 1.18.8

- Details page restyled to match Crunchyroll more closely: a much darker gradient at the top, another behind the title logo, and the logo now scales with the screen instead of filling it
- The line under the artwork stays on one line (age rating, Dub | Sub, up to 4 genres) and shrinks to fit, instead of wrapping into a column
- Average rating shows the number large and bold, My List and Share labels are bold, the bottom button has a dark fade behind it so episodes no longer show through
- DM Sans font on the details page and the More Details page, the same look as Crunchyroll's text

## 1.18.7

- Captions are back to the old size (the larger text from 1.18.6 was removed)
- Details page: dark gradient at the top and another one behind the title logo, so the buttons and the logo stay readable on any artwork
- Details page: the line under the artwork now reads like Crunchyroll's: age rating, Dub | Sub or Subtitled, then up to 6 genres and themes
- More Details opens a full page: the whole synopsis, Content Advisory (age rating and what the themes suggest), Duration (seasons and episodes), Audio and Subtitles
- Watched episodes: dimmed thumbnail, a replay icon on it, and a dark "Watched" label in the corner instead of the length
- The bottom button says "Rewatch E1" once every episode is watched, "Continue Watching E5" when you are part way, and "Start Watching E1" otherwise

## 1.18.6

- Back to the faster, simpler loading of title logos, ratings and Dub | Sub from before 1.18.4. The AniList request cache and pacing, the row-wide prefetch and the saved logo cache were removed because they made the data arrive slower
- Fixed "AniList responded with 429" on the details page: the request is repeated after a short wait, and the last known information is used if AniList keeps refusing
- Player: Auto skip is off by default (it is also switched off once for everyone who had it saved as on). Turn it on in the player settings if you want it
- Player: always asks for the highest quality stream, never starts low
- Player: the seek bar and the skip button use your color (blue by default, pink if you pick it); captions are a little larger and sharper
- Player: the skip button, its icon and the captions scale with the screen size, so tablets and large phones look right

## 1.18.5

- Title logo and Dub | Sub now show on every card: a card shows its title and a first guess at once, and the real data replaces it as soon as it arrives. If a logo image can't be downloaded, the title is shown as bold text instead of an empty space
- A lookup that failed (no connection, AniList rate limit) is no longer saved as "Subtitled"; it is tried again
- The MyAnimeList ids of a whole row are fetched with one AniList request, so the Dub | Sub labels are ready sooner and use far fewer requests
- Real time: saved logos, ratings and dub info are shown instantly but looked up again in the background after 12 hours

## 1.18.4

- AniList: answers are cached on the phone for 30 minutes, identical requests are shared, requests are paced under AniList's 90 a minute limit, and a "too many requests" answer now waits for Retry-After while the last known data is shown. This keeps the app from getting rate limited
- Title logos, age ratings and Dub | Sub are looked up for the whole list as soon as it loads, saved between launches, and the logo images are downloaded ahead of time, so they no longer wait for you to scroll
- Splash screen: its own animation on every Android version. The logo pops in, the name slides up, then it fades into the app

## 1.18.3

- Fixed the crash on opening the app. The blue and pink themes broke the bottom navigation bar; it was found by running the app in an emulator
- Splash screen: black background and a Crunchyroll-style animation (the logo pops, then grows and fades into the app)

## 1.18.2

- The theme setup can no longer take the app down: if anything goes wrong it falls back to the Blue theme
- When the app crashes, the message now shows the error and where it happened, so it can be fixed

## 1.18.1

- Fixed the crash on opening the app: the theme default read the settings file before the app had finished starting
- Pink now stays selected after a restart
- The crash screen, the ANR messages, update notifications and the torrent message say Anikazu instead of Awery
- The status bar icons are light on the dark UI

## 1.18.0

- New colors: Blue is the default accent (the Crunchyroll orange of Anikazu) and Pink is the second choice. Both are tuned for a dark UI
- The app is always dark now. Light, monochrome, Material You and AMOLED options were removed
- More Like This: cards now show the TMDB title logo (bold title when there is none) and "Dub | Sub" or "Subtitled", like the home cards

## 1.17.5

- Hero: a second, stronger fade behind the details so the genres and the synopsis can always be read, even on bright artwork
- The age badge is grey like Crunchyroll's, with light italic text
- A diamond on both sides of "Dub | Sub", like Crunchyroll ("14+ ◆ Dub | Sub ◆ Action, Sci-Fi")
- Anime without a dub say "Subtitled", like Crunchyroll

## 1.17.4

- Title logos: far more anime get one. The TMDB lookup now searches the full title and the title without its season, accepts animation from Japan on a weaker name match, tries up to three candidate entries, and takes a logo in any language (English first, like mjland-web does) instead of only English / Japanese
- A lookup that found nothing is only remembered for ten minutes, and failed requests are retried up to three times, so a hiccup no longer leaves a title without artwork for the whole session
- Hero, details page and cards share the same lookup, so they agree

## 1.17.3

- Hero: the age badge and "Dub | Sub" no longer go missing (they were skipped when the data was already cached); they show at once and update when the real data arrives
- "Dub | Sub" comes only from the MAL-Dubs list, not from one server; with no data it says "Sub" because every anime has subtitles
- Hero genres now include the themes (like Crunchyroll's long list), spoiler tags are left out
- The hero's progress dashes are fat like Crunchyroll's, with an accent fill, and always fit the screen
- Hardsub streams (AnimePahe and any server marked hardsub / HSub) are labelled "Hardsub" and all text tracks are turned off for them, so subtitles no longer show twice

## 1.17.2

- Watch page: choose between Japanese (Sub) and English (Dub) with a toggle; the choice is remembered and switches the stream without leaving the episode (a side is greyed out when that audio is not available)
- Every card has title artwork: the TMDB logo, or the title as bold text when TMDB has none (a failed lookup is retried once)
- Removed the green "airing" dot from home cards

## 1.17.1

- "Dub | Sub" now comes from the community MAL-Dubs list (exact, by MyAnimeList id), with "Partial Dub | Sub" for incomplete dubs and "Sub" otherwise; Anikoto is only the fallback when a title has no MAL id
- The list is downloaded on demand and cached for a day, nothing from it is bundled

## 1.17.0

- Crunchyroll style cards: bigger 2:3 posters with the title artwork on the poster, a ribbon when it is in your lists, title, "Dub | Sub" and a menu button
- Hero and details page show an age badge (7+, 12+, 14+, 18+) from TMDB instead of "HD"; without a TMDB rating it is estimated from the genres
- "Dub | Sub" (or "Sub") is read from Anikoto's episode list instead of a rating
- Small diamonds instead of dots between details

## 1.16.4

- Episode rows: titles are capped at two lines so the download and menu icons never overlap them
- Classic subtitle style is now on by default (your own subtitle font and colors), with a simple description
- Removed the "Quick rewind" setting; added Auto skip, Auto play and Auto next episode toggles under Player (all on by default)
- Home hero restyled like Crunchyroll: rounded "Start Watching E1" button and circular list button, badge + rating + genres row, left-aligned synopsis

## 1.16.3

- Fullscreen now stays in fullscreen: the player no longer snaps back to portrait on its own
- Skip Intro / Outro sits on the bottom row, right next to the fullscreen button
- Play / previous / next are plain again; the dark round bubble stays only on the time and fullscreen button
- New setting Player > "Classic subtitle style" to use your own subtitle font, colors and background

## 1.16.2

- Skip Intro / Outro is now a slim dark pill on the bottom row, no longer covering the video
- Time pill is slimmer, fullscreen button has the dark round bubble in portrait and fullscreen
- Subtitles sit at the bottom with a soft outline and step up while the controls are showing
- Seek bar gets a small break at the start and end of the intro / outro, like YouTube chapters

## 1.16.1

- Player restyled like YouTube: red progress bar and scrubber, dark round bubbles behind play/pause/previous/next so the picture still shows through, dark pill for the time
- Fullscreen button moved to the bottom right with the Material open_in_full / close_fullscreen icons
- Subtitles moved to the bottom of the video so they no longer cover the play button
- Format badge ("HD") is now a slanted parallelogram like Crunchyroll's

## 1.16.0

- Player reworked into a Crunchyroll-style watch page: 16:9 video on top, series name, "E# - Title", format and audio line, download and menu buttons, description, Next Episode card and an All Episodes link
- Fullscreen button (and rotation) switches between the page and the full-screen player; Back leaves fullscreen first
- Next Episode and the Library progress follow the episode you are watching
- Fixed the details page crash ("trying to use a recycled bitmap")
- TMDB title logo shows again on the details page
- Format badge is now a rectangular "HD" instead of "TV"
- My List / bookmark icons fixed, and the episode download icon no longer overlaps the description

## 1.15.0

- Details page redesigned like Crunchyroll: full-bleed artwork with the logo, centered format/genres and star rating, My List and Share row, centered synopsis, Episodes / More Like This tabs
- Sticky top bar that fills in with the title when you scroll, and a sticky "Start Watching" bar with the list button
- New episode rows: 16:9 thumbnail with duration badge, numbered titles, download and menu buttons
- Sort sheet ("Sort by: Oldest / Newest")
- New episode watch page (opens when you tap an episode): artwork with play, series and episode title, description, Next Episode and All Episodes
- Fix a possible recycled-bitmap crash with the anime logo

## 1.14.0

- Theme: episode cards, dividers and thumbnails follow every colour theme (light, dark and the custom palettes)
- Responsive: episode thumbnails and the More Like This grid scale on large phones and tablets

## 1.13.1

- Fix doubled subtitles on AnimePahe (its streams are hard-subbed, so no extra subtitle file is added to them)

## 1.13.0

- Audio choice: servers are labelled "Japanese + English Sub" or "English Dub"; the quality menu has best-of shortcuts for each and remembers your choice
- English subtitles are picked automatically, subbed streams stay first
- New direct Anikoto server (with MegaPlay decoding) that works even when the Anivault server is asleep

## 1.12.2

- Fix crash "trying to use a recycled bitmap" on the home hero while scrolling

## 1.12.1

- Fix crash when opening More Like This / switching tabs
- Toast is now a solid white card with dark text (was unreadable)
- Lighter HD hero images to reduce lag
- Episode button shows 'Watch episode 1' instead of 1.0

## 1.12.0

- Home hero: auto-slides every 5 seconds with a white countdown bar that fills on the active dash, HD backdrops
- Details: Episodes / More Like This tabs, Seasons page listing every season, OVA, special and movie, HD hero, Download All (coming soon)
- Toast notifications (watchlist add/remove, opening seasons, errors)
- Settings: removed Extensions and Reader

## 1.11.0-Beta

### Faster
- **Server picking:** KiroApp streams are no longer probed a second time, the wait for better servers shrinks to 1s once a
  1080p stream is in (3s otherwise), and the Anivault server is woken up as soon as the app starts.
- **Prefetch:** when the episode list opens, the streams of the episode you'll most likely play (where you left off, or episode 1)
  are looked up in the background, so pressing play finds them ready. Duplicate lookups are merged.
- **Episodes:** the details no longer wait for the slowest metadata source (TMDB gets 3.5s, the rest 6s).
- **Rust core** (`rust-core/`, built by CI with cargo-ndk): stream ranking and the season check run natively. Every call has a Java
  fallback, so a build without the library works the same. The real speed-ups are the network ones above, the Rust part is a small CPU saving.

### Fixed / changed
- **Hero:** no dark top any more, the artwork stays bright and only fades into the page colour at the bottom. Works on every theme
  (text, badge, buttons, dashes and the bookmark outline use the theme's colours).
- **Rating shows a star** next to the score.
- **Bookmark is filled** while the title is in one of your lists (home hero and details page).
- **Details page revamp:** the same Crunchyroll-style layout as the home hero: full-bleed art, title logo (or bold title), star rating,
  description, a wide **Watch episode 1 / Continue watching E#** button with square Bookmark and Share buttons. Sizes scale with the screen.

## 1.10.2-Beta

### Fixed
- **Hero is edge to edge like Crunchyroll:** the text, buttons and page dashes now share the same 16dp margins instead of the wide 32dp gap.
- **Bigger mascot** in the header (60dp).
- **Title logos find far more anime.** Matching now tries every title of the anime (English, romaji, synonyms), ignores season
  markers ("2nd Season", "Part 2"), searches both TV shows and movies, accepts near matches (still refusing weak ones),
  and uses larger logo images. It still needs the `TMDB_API_KEY` secret to be in the build.

## 1.10.1-Beta

### Fixed
- **Mascot icon has no background any more.** The TV is a solid, clean cut-out (its face was see-through before), and the header logo uses it directly instead of the launcher icon that was drawn on a dark square.

### Changed
- Slimmer, wider hero buttons. The main button now says **Watch episode 1** (or *Continue watching E#*).
- Back to the 8 fixed-size page dashes under the buttons.

## 1.10.0-Beta

### Fixed
- **Hero no longer looks dark or blurry:** the fade is much lighter and only covers the lower part, and the hero is sized to the cover's shape so it is cropped and scaled less.
- **App icon is just the mascot TV**, transparent, with no black square or background colour. The header logo is the mascot too, without the round card.

### Changed
- **Responsive hero:** title text auto-sizes (up to 3 lines), description, meta line, and the Play and bookmark buttons scale with the screen width
  (phone / large phone / tablet). The Play button's text shrinks to fit "Continue watching E12" and its icon sits next to the text.
- **9 slides** in the hero, with 9 equal page dashes that fit any width.

## 1.9.0-Beta

### Changed
- **Crunchyroll-style home hero.** Full-bleed HD artwork (the high resolution cover) fading into the page, the anime's
  own **title logo** (from TMDB when the build has a `TMDB_API_KEY`, otherwise a bold styled title), a meta line, a three
  line description, a wide **PLAY / CONTINUE WATCHING E#** button with a square outlined bookmark button, and dash page indicators.
- The app now has its own package id, **com.biaruuu.anikazu**. Android treats it as a new app: install it next to the old
  one, and your old library stays in the old app.

## 1.8.0-Beta

### Fixed
- **Library works again.** Saved titles were stored without the separators the Library query looks for, so nothing was ever
  listed. Both the saving and the query are fixed, and titles saved by earlier versions show up too.
- Anything you start watching is added to *Currently watching* automatically (and saved with its poster), so the Library fills itself.

### Changed
- The app is now called **Anikazu** and uses the new orbiting-TV mascot as its launcher icon, splash icon and TV banner.

## 1.7.1-Beta

### Improved
- **More accurate skip times:** they are loaded once the video's real length is known and dropped when they were made for a
  different cut (length differs by more than 25s). Overlaps are merged, times are clamped to the video, and an intro can't
  start in the last third or an outro in the first third. The lookup retries once on a network error, and "no data" answers are remembered.

## 1.7.0-Beta

### Added
- **Skip Intro / Skip Outro / Skip Recap** button in the player, using AniSkip times for the exact season and episode.
  It appears while the segment plays; an outro that runs to the end jumps to the end of the episode.

### Changed
- **Best quality wins:** servers are ranked by resolution tier first (4K, 1440p, 1080p, 720p...), speed only breaks ties.
  Waits a little longer for slow servers so a 1080p stream isn't missed. On a slow connection the player starts on the best
  resolution the network can carry, and HLS streams keep adapting on their own.
- **Quality menu shows resolutions only** (Auto, 1080p, 720p...). Server names are never shown; a failed stream moves on to the next server silently.
- **Episode accuracy:** episodes beyond the season's count or not aired yet are refused instead of guessing.

## 1.6.0-Beta

### Added
- **More streaming sources, ported from KiroApp:** Anivault (MegaPlay, Anikoto, DesiDub), Animetsu (Bee, Koto, Wave, GG),
  Animex, Miruro, Gojo, AnimePahe (Kwik) and AniZone. They run alongside the existing sources and the app still picks the best
  stream automatically; sub and dub are both searched.
- Optional Filipino dub source (needs the build secrets `FIREBASE_PROJECT_ID` and `FIREBASE_API_KEY`; otherwise it stays silent).

### Accuracy
- Sources that support AniList ids use them directly. Title-searching sources use season-aware scoring against every title,
  the start year and the episode count, and refuse weak matches.
- Anivault's title-based sources are checked to be the right season (MAL id when available) before use.
- Each stream is probed before it is offered, and sub/dub is corrected from the playlist's audio languages.
- Stream names now show the server, e.g. "Animetsu Bee - 1080p - Sub".

## 1.5.0-Beta

### Changed
- **Episodes show up instantly.** The list is built from AniList's schedule plus episode details, so you no longer wait for
  streaming sites. Episode names, synopses, thumbnails, runtimes and air dates come from TMDB when the build has a
  `TMDB_API_KEY` (same as KiroApp), otherwise from Kitsu and MyAnimeList. Streams are looked up only when you press play.
- **KiroApp-style episode rows:** thumbnail with an `E5` badge, a *Watched* badge, `5. Title`, `24m · 2026.10.31`, and the synopsis.
  Oldest/Newest sorting now really reverses the list.
- **Airing countdown:** shows still airing get a live "Episode 11 - in 6d 3h 50m 17s" card above the list.
- **English subtitles are picked automatically** (and English is preferred by the player).
- The Play button is ready right away.

### Removed
- Comments (button, tab and the episode menu entry).
- The bottom navigation on the details page. The list now respects the system navigation bar.

## 1.4.0-Beta

### Changed
- **One page for info and watch,** laid out like KiroApp: a full-bleed hero with the **trailer playing on top**
  (the poster shows until it starts, tap the speaker to unmute), rating / format / status, the title and genres,
  a big **Play** button, Bookmark / Comments / Share actions, the synopsis with More, the season picker, and the
  episode list with an Oldest / Newest sort. The bottom tabs are gone.
- Episode rows have bigger thumbnails and bolder titles.
- The audio boost has its own icon (equalizer bars) instead of the HD quality icon.

## 1.3.0-Beta

### Changed
- **Watch page revamp.** No more searching or source dropdowns. The page uses the AniList id: it shows the title,
  a tagline (status, year, episodes, score, genres), the description, a **Play episode 1** button, a season picker
  and the episode list, all loaded automatically.
- **Info page revamp.** Score, status and format in the header, genres as highlighted chips above the tags, a bigger title and a "Watch now" button.

### Added
- **Video quality picker** in the player: Auto, 1080p, 720p, 480p... Renditions inside the stream are switched
  directly, other resolutions switch to the best server that has them.
- **Audio boost** (Off, +10 dB, +20 dB) in the player settings, remembered between videos. Like in KiroApp.

## 1.2.0-Beta

### Added
- **Automatic server.** There is no server list anymore. Every built-in source is asked at the same time, dead
  streams are dropped, and the best one is played: highest resolution first, then speed, subbed before dubbed.
  If a stream fails during playback, the next best one starts by itself.
- **Subtitles are on automatically** (English first). Tracks from all servers are merged, downloaded to the device
  so they don't depend on the site, and checked (HTML error pages are skipped). `.vtt`, `.srt` and `.ass` are supported.
  English captions are hidden on dubs unless they are CC/SDH.
- **Seasons tab.** The old "Relations" tab now lists every season, part and movie of the franchise (found through
  AniList prequel/sequel links). Tap one to open it.
- Episode lists are merged from all sources, capped by AniList's episode count for finished shows, and named using MyAnimeList titles.

### Removed
- The tracking button on the info screen.
- The "Skip 1:00" button in the player.
- The manual source picker on the watch screen.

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

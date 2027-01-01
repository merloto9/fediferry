# Changelog

All notable changes to FediFerry are recorded here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project uses
[semantic versioning](https://semver.org/spec/v2.0.0.html).

Each release's APK is attached to its
[GitHub release](https://github.com/merloto9/fediferry/releases) and is what
Obtainium installs.

## [Unreleased]

## [0.27.0] — 2027-01-01

App and server work in any combination. An older server drops what a picked
post says (title, channel, …) and does not pass Lemmy communities on to the
project's other phones. Update the server and every phone before unticking
Lemmy under *Fill placeholders from*: 0.26 and older cannot read that channel's
settings afterwards.

### Added

- **Lemmy communities in Sources.** Add one as `memes@lemmy.world` or by its
  link, no account needed. Its title, text, community, author and picture
  description are there for your placeholders; the description becomes the
  alt text. Posts marked as sensitive are covered until you ask.

- **Subreddits in Sources.** Add one as `r/memes`; it opens in a browser tab,
  as Reddit no longer lets apps read its posts. Open a post there and tap the
  button at the top to make a draft of it, or keep it from the menu and read
  on. Signing in, if Reddit asks, stays between you and Reddit.

- **Look for something in Sources.** Search for words or `#tags`, show one
  source, several or a whole platform, pick a time, or one of the hashtags the
  posts carry. On Lemmy words are searched in the whole community; elsewhere,
  and for a time, the posts are read through a part at a time. YouTube only
  says roughly how old a post is.

- **Manage sources** is one place for everything about them: what you follow
  per platform, its newest post or what is wrong, a switch to hide a source on
  this phone without removing it, and what its posts put into a draft.

### Changed

- **Sources is one feed to scroll.** Everything you follow is mixed together
  and reads on as you scroll. Show posts large or as tiles, and order them by
  popular, newest or best of the week where the platform can. A source that
  fails is named and the others go on.

- **A draft opens on its picture.** It fills the screen's width, several are
  swiped through, and text, hashtags, description and the rest follow below.
  Scrolled down, the picture stays in the top bar. *Ready* is always in reach,
  next to what is still missing; tapping that goes there.

- **Drafts open and close faster.** Picture and text show at once from the
  list, while the newest version, the channels and the edit lock are read at
  the same time. Going back no longer waits for the server: changes are saved
  in the background, and kept on the phone until there is a connection. A
  change another phone got ahead of is not written over it; the app says so.

- **Source modules moved** from Settings to *Sources → Manage sources*. Your
  recipes are unchanged; *Settings → Placeholders* keeps the names.

### Fixed

- With a server connected, a picture picked in Sources keeps its post's text
  and channel name, so `{caption}` fills again, and it is no longer trimmed
  like a screenshot.

## [0.26.0] — 2026-12-31

App and server work in any combination; an older server reads only the last
90 days for Analyze, and reads them as slowly as before. The hashtag picker
needs a server of this version for what is active on the instance, the search
there and suggestions from the picture; the rest works with an older one.

### Added

- **Picking hashtags is new.** The editor shows a post's hashtags above the
  text; *Add* opens a sheet that stays the same height however many hashtags
  there are, with a search and pages to swipe through: a mix for you, ones that
  often go with those picked, ones whose posts do well for you, ones active on
  your instance, suggestions from the picture by your alt-text model (only when
  you ask), and every hashtag you have ever used, by use or A–Z. Nothing is
  ticked by itself. After the update your list, how often each hashtag was sent
  and what your channels start posts with are all there; the rest comes from the
  posts already on your channels, read when the app first opens.
- The search also finds hashtags on the channel's instance.
- The editor says when picked hashtags would not be posted because the text has
  no `{tags}`, and inserts it with a tap.
- Analyze takes any period within the last year: 7, 30, 90 or 365 days, this
  month, last month, or a first and last day of your choice. Periods are whole
  days in your time.
- Analyze says when its numbers were read, that newer ones are on their way or
  could not be read, and when they do not reach back over the whole period.
- **Nightly builds** of what is on `main`, for testing new features early.
  *FediFerry Nightly* is an app of its own next to the release, with its own
  data. Signing in through a FediFerry server needs a server with this change.

### Changed

- **Drafts and Review show posts as a grid of pictures**, three in a row and up
  to the edge, without text, channel or labels below them. Folders in Review
  stand in a row above. A post without a picture shows its text.
- Drafts and Review have a search in place of the title, for text, hashtags,
  picture descriptions, channels, sources, labels and folders, and filters for
  channel, hashtag, label, source and missing picture descriptions, each with
  how many posts are left. In Review a search looks into the folders too.
- *Back* first ends a selection or search in Drafts and Review.
- Analyze loads faster. It reads posts and interactions side by side, fetches
  only the interactions that are new, keeps the last numbers over a restart of
  the app, and switches to a shorter period without reading again.
- App and server are released together, and only when both pass: the signed
  APK has to update the last release in place, and the server has to take over
  its data.

### Fixed

- Analyze counted at most the latest 800 interactions and 400 posts without
  saying so. It now reads up to 2,400 interactions and more posts at a time,
  goes further back with each reading, and says from when on it is complete.
- A reply to a post older than the period counted as a mention.
- Analyze showed an error for a moment when the period changed while reading.
- Analyze shows weekday names in the app's language right after it changes.

## [0.25.1] — 2026-11-26

App only; the server stays at 0.25.0.

### Fixed

- A channel can sign in again from its settings without being removed, as
  Analyze asks channels connected before 0.25.0 to. Signing in again keeps
  the channel with its schedules and planned posts. Removing it instead
  left planned posts failing with "not found"; to send those, take each
  back to draft, pick the channel again and plan it.

## [0.25.0] — 2026-11-26

Needs the app and the server updated together; an older server keeps
working, but without Analyze.

### Added

- **Analyze**, a new space next to Sources: followers and how they grew,
  posts in the last 7, 30 or 90 days with their favourites, boosts and
  replies, the best weekday and hour to post, which hashtags do well, top
  posts, interactions per day and the most active accounts. Per channel or
  all channels together.
- FediFerry notes each channel's follower count once a day (on the server,
  or on the phone without one), since Mastodon reports only today's. Growth
  shows from the day this version is installed.
- To show who interacted, FediFerry now asks Mastodon to read notifications.
  Accounts connected before keep working; Analyze offers to sign them in
  again to add interactions.

## [0.24.0] — 2026-11-26

Needs the app and the server updated together; an older server keeps
working, but without the option.

### Fixed

- "Add new hashtags when a post is sent" works with a FediFerry server too.
  It is now a project setting: every phone in the project shares it, and the
  server follows it when it sends a post. Before, the switch only affected
  posts sent from the phone itself.

### Changed

- The server counts hashtag use the way the phone does: every hashtag in
  the text that went out, including ones written into the body, not only
  the picked ones.

## [0.23.1] — 2026-10-20

Only the app changed; a 0.23.0 server needs no update.

### Changed

- Publishing folds the "Published" section away by default, so the queue
  is what the screen shows. One tap on its heading, which shows how many
  posts it holds, opens or folds it.

### Fixed

- Reddit posts shared to a server get their picture again. Reddit refuses
  to redirect a share link (`…/s/<code>`) for many servers, so the server
  never found the post. The phone now follows the link before uploading
  and sends the post's own address, with the share id and tracking tags
  left behind; the server only needs Reddit's embed page, which it still
  answers. A link the phone cannot follow goes up as before.

## [0.23.0] — 2026-10-20

### Added

- Schedules can be listed alphabetically, by their next free slot, or in
  an order of one's own (arranged with the arrows on each schedule). Plan's
  "Next free slot of" lists them in the same order as Schedules does. The
  choice is kept on the phone.

### Changed

- Drafts and Review show posts as tiles again, as the original app did: a
  grid of square pictures with the start of the text under each.
- Review works like a file manager. The top shows the folders as tiles,
  with up to four of their pictures, and the posts in no folder. Tapping a
  folder opens it; back returns to the top. A folder is renamed or deleted
  with a long press on its tile, or from its own top bar. A label still
  shows its posts from every folder.

### Fixed

- The server's log says why a shared link could not be read ("Reddit
  returned 403", "Reddit page has no post") instead of only the kind of
  error. Messages that could carry the shared link are still left out.

## [0.22.2] — 2026-10-15

### Fixed

- Posts copied into a server project keep their stage even when they had
  been copied before as bare drafts (with "Copy them as drafts" in 0.22.0):
  the old draft is replaced by the copy in review. A draft the project has
  moved on since is kept instead of making a second post.
- A server older than the app no longer turns the phone's posts into bare
  drafts. Connecting says so, the posts wait on the phone, and "Copy them
  over" brings them across in their stage once the server is updated. The
  server now reports this ability in its health check.

## [0.22.1] — 2026-10-15

### Changed

- Connecting a phone that has a project of its own to a server project now
  asks first. A warning lists what will be copied, with a way back that
  leaves everything as it was. On the go-ahead the phone's project is
  mirrored into the server's: drafts stay drafts, posts in review stay in
  review with their folders and labels, planned posts are planned on the
  server for the same time, and channels move over with their accounts,
  settings and upload schedules. Settings are merged instead of replaced:
  hashtags and AI models (with their keys) from both sides are kept, and
  hashtag counts are added up. Where both sides have the same thing
  differently, or a different default template, AI model or channel, you
  choose whose to keep.

### Fixed

- Joining a server project no longer drops this phone's templates, hashtags
  and AI models when the project already had settings.
- AI models still set up the old single-model way are synced to the server.

## [0.22.0] — 2026-10-15

The new FediFerry: one app for a project on this phone or on a FediFerry
server, tried out as NeoFerry (0.0.1–0.2.1) and now replacing the original.
It installs as an update. Everything carries over: each account becomes a
channel with the template it used, the inbox moves to Review as it was
written, and every stack becomes a review folder. Posts that were queued at
the moment of the update wait in Review to be planned again.

From this release on, FediFerry is signed with its own key instead of the
public debug key; the update takes the new key over in place (Android 9 and
later).

### Added

- **Clean up is back in the editor.** *Clean up* opens on the picture: draw
  over what should go and choose fill, crop away, blur, pixelate or *Erase
  with AI*. An erase comes with its own instruction for this picture and a
  choice of image model; tick *Remember* to keep the areas as a profile, so
  the next screenshot from the same app is cleaned without drawing. Works with
  a FediFerry server too, which now erases with the project's image model.
- **Pick the alt-text model per post.** With more than one alt-text model,
  *Model: … ▾* under the alt text chooses which one describes the pictures;
  Settings still sets the default.
- **Trimming suggests again.** The trim dialog starts on the trim the
  screenshot detector found, and *Suggested* puts it back.
- **Screenshots are trimmed and cleaned with a server too.** Shares sent to a
  FediFerry server are trimmed (when *Trim screenshots* is on) and cleaned with
  the default profile, as on the phone; *Undo edit* restores the original.
- **The queue shows what Mastodon holds, with a server too.** Posts a
  channel's instance has scheduled — from the phone, the original FediFerry
  app or Mastodon itself — now show in the queue in server mode as well, and
  can be moved there or taken back into review; taken back, the server
  publishes them. Every post in the queue says who sends it: Mastodon, the
  server or this phone. Their times count as taken when planning into a slot.

### Security

- **Releases are signed with a private key.** Until now every release was
  signed with the repository's public debug key, so anyone could have built an
  "update". The release key takes over through key rotation: on Android 9 and
  later the update installs in place, and the debug key is no longer accepted
  on its own.
- **Signing out revokes the token.** Removing a channel, giving a channel
  another account, or deleting a server project now revokes the account's
  token at its instance, so no copy of it keeps working.
- **Moving accounts to a server moves them.** The phone forgets its copy of a
  token once the server has it, and hands over what the server needs to revoke
  it later.
- **Moving to a new phone no longer breaks the app.** Tokens are kept out of
  backups and device transfers; if the token store cannot be opened, it starts
  over and accounts are signed in again instead of the app failing at start.
- **Deleting an AI model deletes its API key on the server.**
- **Sign-in uses PKCE.** On the phone and through a server, the code coming
  back from the instance is only worth a token together with a verifier that
  never leaves the side that started the sign-in, so an app that catches the
  redirect gets nothing. A stray redirect no longer cancels a sign-in under way.
- **The server is stricter about what it talks to and accepts.** Instances
  must be public host names, and the server refuses to connect to private,
  loopback or link-local addresses (`FEDIFERRY_ALLOW_PRIVATE_HOSTS` lifts this).
  A sign-in may only come back to the app; a sign-in left for more than 30
  minutes has run out; and a channel's token can no longer be overwritten or
  removed as a "secret".
- **Stored secrets are bound to where they are kept**, so a value copied into
  another row does not open; existing ones are bound on the first start. A new
  `master.key` is created readable by the server only from the start.
- **A changed app scheme no longer breaks sign-in.** The phone notes which
  redirect each instance registration was made for and registers again when it
  changes.

### Changed

- **One app, two places a project can live.** The phone works on its own
  project or on one on a FediFerry server, and both use the same screens:
  Drafts → Review → Publishing, and Sources. The Inbox, the old editor and the
  Queue are gone. On the update, everything in the inbox moves to Review as it
  was written, and each stack becomes a review folder.
- **Channels.** A channel is where a project's posts go: one fediverse
  account, what its instance takes, and how posts there start. A project can
  have several. Each channel has its own post settings — text, hashtags,
  visibility, content warning, alt text — in place of templates picked per
  post; the editor's template menu is now *Rewrite*, and moving a draft to
  another channel writes it again from that channel unless its text was
  changed by hand. Accounts and templates of an earlier version become
  channels on the update.
- **Platforms are detected.** Connecting an account reads which software the
  instance runs. Only Mastodon can be connected so far; Pixelfed and others are
  known and refused with a clear message. What an instance takes (characters,
  pictures, alt text …) is shown on the channel's page and checked before a
  post can be ready.
- **Settings are regrouped** into *Project* (this phone, or a FediFerry
  server), *Channels*, and the project's posts settings: hashtags,
  placeholders & sources, sharing & posting.
- **Planning a post shows what is planned.** *Plan* lists every schedule of
  the post's channel to pick from, with its next free slot. *Pick a time* opens
  a calendar that marks the days that already have posts, lists them for the
  chosen day, and names the times already taken.
- **Without a server, posts planned for later go to Mastodon** with their
  time, so the phone need not be on then; Publishing shows Mastodon's queue,
  where a post can be moved or taken back to review.

- **No more library: a post goes Drafts → Review → Publishing.** With a
  FediFerry server, a share becomes a draft straight away — Save for later
  keeps it there, Compose opens it, Post now sends it — and the Library space,
  its folders and its tags are gone. Shares still waiting to upload show at the
  top of Drafts. When the server is updated, pictures in the library that no
  post used become drafts of their own, so nothing collected is lost.
- **Posts are not kept once they are out.** The server deletes a published
  post and every picture no other post uses; deleting a draft does the same.
  Publishing shows the latest posts as Mastodon has them, read live from each
  channel, and opens one on Mastodon when tapped. Without a server, a post and
  its pictures leave the phone once Mastodon has it, and the *keep posted
  items* setting is gone. Posts kept by an earlier version are cleared once.

- **Deleting asks first.** The trash button in the inbox (for the selected
  posts) and in the editor now asks whether to delete the post — or the
  selection — permanently, with its pictures: *Yes, delete* or *Back*.

## [0.21.2] — 2026-10-07

### Fixed

- **Pinterest links of saved pins are cleaned again.** Most shared memes are
  pins saved from another pin, and Pinterest's page for one names the pin it
  was saved from. FediFerry took that for a different pin, kept the link with
  the sharer's details and warned that it couldn't be confirmed. The check now
  reads which pin the page's own data is about, so such links are cleaned
  (for example `pin.it/xFVZtwRF8`). A pin that doesn't exist still fails the
  check, and *Clean older links* catches links that were kept before.

## [0.21.1] — 2026-10-07

### Changed

- **Alt text in full screen sits behind an ALT badge**, as in Mastodon's app.
  It used to run along the bottom all the time, and a long one covered the
  picture. Tap *ALT* in the bottom-left corner to show it — long text scrolls
  within a limited height — and tap again to hide it. Applies in the editor
  and on a scheduled post's screen.

## [0.21.0] — 2026-10-07

### Added

- **German.** FediFerry's screens, messages and notifications come in English
  and German. *Settings → Language* picks one or follows the phone; on
  Android 13+ it is also in Android's per-app language settings. More
  languages can be added without changing the settings screen.
- **Full screen pictures.** Tap the picture in the editor to see it full
  screen; pinch or double-tap to zoom, and its alt text shows along the bottom.
- **A scheduled post's own screen.** Tap a post in the Queue to see everything
  about it — pictures (full screen on tap), alt text, text, content warning,
  visibility, account and the exact date and time — with *Change time*,
  *Make a draft* and *Cancel post*. It is read fresh from Mastodon each time.

## [0.20.0] — 2026-10-07

### Added

- **Make a draft from a scheduled post.** In the Queue, a post's menu has
  *Make a draft*: FediFerry downloads its picture and copies it into a new
  inbox draft with its text, hashtags (ticked again, with `{tags}` back in
  place), content warning, visibility, alt text and account. Keep the
  scheduled post, or cancel it — only once the draft is made. This is how a
  scheduled post gets edited, as Mastodon cannot change its text or picture.

## [0.19.1] — 2026-10-07

### Fixed

- **The hashtag menu works for drafts from before 0.12.** Those drafts had
  their hashtags typed into the text and no list of their own, so *Adjust
  Hashtags* showed only a note and nothing to tick. When such a draft is
  opened now, its hashtag lines become the post's ticked hashtags and `{tags}`
  takes their place. The post still says the same; several hashtag lines
  become one, and hashtags inside a sentence stay where they are.

## [0.19.0] — 2026-10-01

### Added

- **Schedule a post with Mastodon.** Long-press one post in the inbox and tap
  the clock to pick a day and a time. FediFerry uploads it at once with Mastodon's
  own scheduling, so the server holds the post and its time: the app keeps no
  schedule and need not be running when the post goes out.
- **A Queue tab**, between Inbox and Sources, showing what each account has
  scheduled, read fresh from Mastodon every time. Change a post's time or
  cancel it from there.

### Changed

- FediFerry now asks for permission to read your posts (`read:statuses`), to
  show the Queue. Accounts connected before are asked to reconnect there; the
  server registration is renewed on that sign-in.
- When Mastodon rejects something, its own reason is shown, for example a time
  too soon or the daily limit reached.

### Removed

- Posting several posts at once: *Post selected* and *Post spaced out* in the
  inbox, and *Post all* and *Post all, spaced out* on a stack. Posts go out one
  at a time, now or scheduled.

## [0.18.3] — 2026-09-29

### Fixed

- **Clean older links now checks every link in a post.** It used to look only
  at the link a post was shared with, so a Pinterest or Reddit link added to
  the text by hand, or in a post shared from another service, was missed.
  Every such link in the text is now tested and swapped for its clean form
  where one is confirmed. Only whole links are swapped, so a link that starts
  the same as a longer one is left intact. The summary counts links.

## [0.18.2] — 2026-09-29

### Fixed

- **Older Pinterest and Reddit links can be cleaned.** Posts shared before
  0.17.1 kept the link as shared, including the part that says who shared it.
  On the first start after updating, FediFerry offers once to check the links
  of the posts still in the inbox (drafts and failed posts). Each link is
  tested as a new share's would be; one that can't be confirmed is kept and
  marked in the editor, and an edited post text gets the clean link too. Ask
  again from Settings → Sharing & posting → *Clean older links*.

## [0.18.1] — 2026-09-28

### Fixed

- **The screen no longer twitches while you type.** On Android 15 and 16 the
  app is drawn edge to edge, and the window was panned to keep the cursor
  above the keyboard while the page scrolled it into view too; the two undid
  each other on every keystroke. The window now resizes for the keyboard, and
  the editor, Settings and Clean up end above it.

## [0.18.0] — 2026-09-28

### Added

- **Stacks in the inbox.** Posts can be put on stacks you name — "To
  research", "For the weekend", "Ready to post" — and the inbox shows each as
  a section that folds open and shut, remembered per stack. Shares arrive in
  *New*. Move posts from the inbox (long-press, *Move to stack*, or make a
  stack on the spot) or from the editor (*Stack*). A stack's menu posts all of
  it, now or spaced out, renames it, or deletes it; deleting sends its posts
  back to New instead of losing them.

## [0.17.1] — 2026-09-27

### Fixed

- **Reddit links no longer carry the share that made them.** The Reddit app
  shares a `/s/` short link, or a permalink with `share_id` and `utm_` tags —
  no name, but tied by Reddit to the account that shared it. The post now gets
  the plain permalink, once Reddit's embed page confirms it is the same post;
  otherwise the shared link is kept and you are warned, as with Pinterest.
  Plain permalinks and `redd.it` links are left as they are.

## [0.17.0] — 2026-09-27

### Fixed

- **Pinterest links no longer say who shared them.** A link shared from
  Pinterest leads to an address with the sharer's Pinterest user id and an
  invite code, and that went into `{link}`. It is now replaced with the plain
  address of the pin, after checking that address still shows the same pin —
  Pinterest answers a missing pin with a page too, so the check compares the
  pin itself. Short `pin.it` links are followed without loading their page.
- When a clean link can't be confirmed, the shared one is kept and you are
  warned: at share time, and in the editor, which can take the link out of
  the post. This happens even with fetching images from links switched off.

## [0.16.0] — 2026-09-24

### Changed

- **Hashtags are in an order now.** *Settings → Hashtags* and each template's
  hashtags are alphabetical — ignoring case, with Ä beside A. The editor's
  *Adjust Hashtags* list puts the hashtags you have sent most often first,
  and the rest alphabetically. Every hashtag a post goes out with counts,
  wherever it came from, and the posts already sent are counted on updating,
  so the order is right from the start. Removing old posts keeps the counts.

## [0.15.0] — 2026-09-23

### Added

- **More than one AI model.** *Settings → Alt text* and *Settings → Image
  clean-up* now hold a list of models, each with its own name, endpoint, model
  and API key, one of them the default. The model you had set up moves into
  the list as its default on first launch, key included — nothing to redo.
- **Pick the model per picture.** *Model: … ▾* under the alt text in the
  editor, and under the AI instruction on the Clean up screen, uses another
  model for that picture; the default stays as it is.
- **Test a model.** *Test* on each model sends one tiny picture and reports
  whether it works, how long it took, the model the server ran, token use —
  thinking included — the rate limits the server announces, and whether the
  model is in the server's own list. Errors are put in words.
- **A footer** at the bottom of Settings with the app's name, its version and a
  link to its source.

### Changed

- API keys for AI models are stored encrypted, like the Mastodon tokens,
  instead of in plain settings, and are never shown again once saved.
- The endpoint, model and key fields no longer autocorrect, and spaces are
  taken out of addresses: a keyboard's autocorrect could split
  "generativelanguage" in two.

### Fixed

- **A failing Gemini request said only "returned 400".** Google's
  OpenAI-compatible endpoint sends its error wrapped in a list, which was not
  read, so its explanation — "Missing or invalid Authorization header", say —
  never reached you.

## [0.14.2] — 2026-09-23

### Fixed

- **Generated alt text came back cut off** — the first sentence, the last, or
  a fragment that made no sense. The request allowed the model 300 tokens,
  and models that think before answering — Gemini 2.5 and 3 among them, and
  Gemini 3 cannot be told not to — spend part of that limit thinking. What
  was left ran out mid-sentence, and the app kept the fragment as though it
  were the whole description. The limit now leaves room for the thinking; an
  answer that is still cut off is asked for again with more room, and one
  cut off even then is reported instead of saved.
- A reply sent as a list of text parts, as some compatible servers do, is now
  read whole.
- A description longer than Mastodon's 1500 characters is shortened at a
  sentence end; before, the upload would have been refused.

## [0.14.1] — 2026-09-23

### Fixed

- **Obtainium did not offer 0.14.0.** Its APK was attached, but GitHub's list
  of releases — what Obtainium reads — kept showing 0.14.0 without it, so
  0.13.0 still looked like the newest installable version. The same code,
  published again, so the file is listed.

## [0.14.0] — 2026-09-23

### Changed

- **Settings is no longer one long list.** It opens on an overview in four
  groups — Account, Posts, Pictures, App — and each entry says what it is set
  to right now ("@you on mastodon.social", "3 templates · default: Meme",
  "Undo 5s · fetches from links") and opens a page of its own. Hints elsewhere
  in the app now name the page they mean, instead of "further down".

## [0.13.0] — 2026-09-23

### Added

- **Appearance settings.** *Settings → Appearance* chooses the theme (system,
  light or dark), the colours (FediFerry's own, or the wallpaper's on Android
  12+) and the contrast (system, standard or high). High contrast keeps every
  text colour at least 7:1 against its background; standard at least 4.5:1.
  *System* follows Android 14+'s own contrast setting.
- **Sent hashtags can join the list.** *Settings → Hashtags → Add new hashtags
  when a post is sent* — off by default — adds every hashtag a post went out
  with that the list does not have yet: typed in the editor, added by a source,
  or written straight into the text. Only posts that actually went out count,
  and a link's `#section` or a bare `#1` is not taken for a hashtag.

### Changed

- The editor's **#** button beside the template is now a text button,
  *Adjust Hashtags*, with an arrow showing whether the panel is open.

### Fixed

- **Too little contrast on some phones.** On Android 12+ the app always took
  its colours from the wallpaper, which carry no contrast guarantee and on
  some phones turned menus red. It now uses its own palette by default — every
  colour role set, where before most fell back to Material's purple — with the
  wallpaper's colours an option. Even then, any accent that comes out red is
  replaced, so red means a warning and nothing else.
- The hashtag panel in the editor sat on a colour wallpaper palettes often
  make pink, with ticked chips in nearly the same shade. It is now a neutral
  raised surface with an outline.
- The inbox's Draft / Posted / Failed labels were drawn as disabled chips, at
  38 % opacity; they are now solid labels, Failed in the warning colours.
- A picture's background in the inbox was near-invisible in dark mode.
- The status bar's icons followed the phone's dark setting rather than the
  app's, which could leave white icons on a white bar. Opening the app in dark
  mode no longer flashes a white window first.
- The hashtag chips under *Settings → Hashtags* were twice as tall as they
  should be, with their label pushed off centre, because the remove button
  inside each was full size. It is now a chip-sized icon.

## [0.12.0] — 2026-09-23

### Added

- **Hashtags are picked per post.** The **#** button beside the template in the
  editor opens the hashtag list inline, on its own background, with the
  template's picks ticked: tick more, untick some, or type one just for this
  post. *Settings → Hashtags* keeps the list; each template ticks its subset
  instead of a free-text field.
- **`{tags}` is filled when the post is sent**, not when the draft is written.
  The editor shows `{tags}` and says underneath what it will become, so the
  hashtags stay editable to the end, and a `{tags}` typed by hand works too.
- **`{tags}` is reserved**: it cannot be renamed or deleted, only given a
  recipe per source — set 9GAG's to `{hashtags}` and a post's 9GAG tags arrive
  ticked beside the template's. Every source starts with none.
- **Choose whether a source's hashtags join.** *Add the source's hashtags* on a
  template sets the default; the same checkbox in the editor's hashtag panel
  decides for one post, listing what the source offers. Unticking takes the
  source's hashtags away but keeps any the template picked as well.
- **Source modules.** Each source — 9GAG, Pinterest, Reddit, YouTube — is now a
  module of its own, and *Settings → Source modules* lists them: what each does,
  the links it recognises, the fields it sends, and what every placeholder
  takes from it, edited in one place per source.

### Changed

- *Settings → Placeholders* now holds only the names; each source's recipes
  moved to its module.
- Updating collects every hashtag the templates used into the new list, so no
  template loses its tags. Drafts saved before keep their text as written.

### Fixed

- A share the app could not read left an empty temporary file behind in its
  cache every time. The copy is now removed when reading fails.

## [0.11.0] — 2026-09-22

### Added

- **Placeholders you define, per source.** *Settings → Placeholders* holds
  placeholders like `{caption}`, and for each source — 9GAG, Pinterest, Reddit,
  YouTube — a small recipe saying what fills it, written with the fields that
  source sends: `{title}`, `r/{subreddit}: {title}`, or nothing. Tapping a
  field inserts it, and *What does each source send?* lists them all. 9GAG now
  also sends the post's hashtags, section, author and its own image
  description; Pinterest its description; Reddit the subreddit; YouTube the
  channel name.
- **Templates choose their sources.** *Fill placeholders from* on each template
  says which sources' data it uses. From an unticked source its placeholders
  stay empty; the tags and link still come through.
- A template body that uses a placeholder nothing defines says so, instead of
  posting the braces.

### Changed

- **`{caption}` no longer fills from Pinterest.** It prefilled posts with
  Pinterest's own stock text. It is now a user-defined placeholder, seeded with
  what it meant before everywhere else — the title on 9GAG and Reddit, the post
  text on YouTube — and can be changed or deleted like any other.
- Switching template in the editor keeps the source's text. The body used to
  lose `{caption}` on a switch, because the fetched title was never kept.
- **Visibility and alt text explain themselves.** Each choice now says what it
  does, under the chips, for the option picked: who can see a post and whether
  it can be boosted, and where an alt text comes from and what happens when
  there is none. Visibility uses the names Mastodon's own apps use — *Quiet
  public*, *Followers only*, *Private mention* — and the chips wrap instead of
  running off a narrow screen.
- A *Private mention* that mentions nobody says it would reach nobody, and a
  template set to *Generated* alt text says so when no model is set up.
- The editor's alt text field says what to write in it.

## [0.10.0] — 2026-09-22

### Added

- **Sharing from Reddit.** Share a post from the Reddit app and what it carries
  is fetched instead of waiting for a screenshot: the original picture, a
  gallery's first picture, a GIF as its much smaller video, or a video with its
  sound. The post's title fills `{caption}`. The app's `/s/` share links, full
  post URLs and `redd.it` links all work, and no Reddit account is needed.
- Videos without a download that carries their sound are declined rather than
  posted silent, and text posts fall back to the screenshot path as before.

## [0.9.0] — 2026-09-22

### Changed

- **Waiting says what it is waiting for.** Every fetch from a server now shows
  a loading screen naming what is being fetched and from where: a channel's
  community posts, a picture being downloaded from YouTube, the picture behind
  a shared Pinterest or 9GAG link, a channel being checked before it is added,
  the Mastodon sign-in, and an AI clean-up. Pictures in a channel hold their
  place while they load, and a fetch that runs long says it is still working.
- Sharing a link used to wait up to fifteen seconds with nothing on screen
  while its picture was fetched. It now shows a card over the app the share
  came from. Screenshot shares stay invisible.
- Adding a channel closed the dialog and then showed nothing until YouTube
  answered. It now shows that the channel is being checked.

## [0.8.0] — 2026-09-22

### Added

- **Sharing from Pinterest.** Share a pin, by `pin.it` link or full URL, and the
  picture is fetched instead of waiting for a screenshot — at the size Pinterest
  keeps, not the 736-pixel preview. The pin's title fills `{caption}`, without
  the keyword tail Pinterest appends for search engines. No Pinterest account is
  needed or asked for.
- Video pins are declined rather than resolved. Their preview is a cover frame,
  and posting a still of a video without saying so is the failure the 9GAG
  resolver was written to avoid; the share falls back to the screenshot path.
- **An opt-in log, and a button to send it.** *Settings → Diagnostics* records
  what the app does — a share arriving, a resolver declining, a post failing and
  why — and hands the file to any messenger through the share sheet. Off by
  default, one rotation kept, a quarter of a megabyte each. Events only: no
  access tokens, no post text, and links reduced to their host.

## [0.7.0] — 2026-09-22

### Added

- **Content warning presets, German first and English second.** 33 warnings in
  seven groups — violence and death, mental health, sexuality and body, hate and
  discrimination, substances and food, stimuli and phobias, animals, tone and
  context — reachable from a sheet next to the content-warning field in the
  editor. Picking one fills the field, which stays editable, so a preset can be
  reworded or replaced by something hand-written. Picking a second appends it,
  because posts warn for violence and blood at once far more often than for
  either alone; picking an applied one takes it back out again.
- **A template's default content warning is finally reachable.** The field
  existed in the data model and was copied onto every item the template made,
  but no screen ever showed it. The template card in Settings now has it, with
  the same preset sheet.

## [0.6.0] — 2026-09-18

### Added

- **A Sources space beside the Inbox.** Follow YouTube channels, browse their
  community posts at the size they deserve, and tap a picture to land in the
  same editor a share or a screenshot reaches. The post's own text feeds
  `{caption}` and its permalink feeds `{link}`.
- Only the subscription is stored. Posts are fetched live and never persisted —
  they are someone else's content, and only the picture actually chosen becomes
  an item.

### Fixed

- **Typing was close to impossible.** Every text field was bound to a value that
  travelled through a StateFlow, and for the settings fields through DataStore
  and back off disk. Each keystroke was followed a frame later by the field
  being handed an older string, so the cursor jumped and characters arrived out
  of order. Fields now own their text while focused and follow outside changes
  only when they do not.
- **Settings could be lost on the way out.** Saving ran on the screen's own
  coroutine scope, which is cancelled the moment the screen is left — so typing
  a value and going straight back discarded it. Saving now outlives the screen
  that asked for it.
- **A failed call to a configured endpoint said only its status code.** "vision
  endpoint returned 404" cannot distinguish a mistyped URL from a model the
  service does not have, and those need opposite fixes — while the server had
  said which all along. Both the alt-text and image endpoints now quote the
  server's own explanation and add a hint for the common codes. Only the error
  message is quoted, never the whole body, since a rejected request can echo the
  image back.

### Notes

- YouTube publishes no API for community posts: the Data API covers videos,
  channels, playlists and comments and stops there. The channel page's own
  embedded JSON is the only route, which makes this the most fragile thing in
  the app. It is written to fail loudly rather than quietly — "the page changed"
  and "this channel has no posts" are reported differently.

## [0.5.1] — 2026-09-18

### Added

- A prompt field on the Clean up screen, so the model can be told what to do for
  *this* image rather than only through the default in Settings. It appears once
  an area is actually going to the model.

### Fixed

- **"Erase with AI" looked like a dead button.** When no model was configured —
  or the call failed — the marked areas were quietly filled from their
  surroundings and nothing said so. The pipeline had reported the fallback all
  along; the repository discarded it. The outcome now reaches the user, and
  choosing the treatment says up front when no model is set up.

## [0.5.0] — 2026-09-17

### Added

- **Erase with AI**, a fifth cleanup treatment for overlays sitting on detail,
  where filling from the surroundings only smears. `ImageEditProvider` is an
  interface beside `AltTextProvider`, with the endpoint, model, key and
  instruction configured in Settings — no vendor is named in the code.
- Because inpainting has no standard request shape, the wire format is a setting
  rather than a guess: multipart for the OpenAI images/edits family, JSON with
  base64 for the Stable Diffusion derived servers. Mask polarity is configurable
  the same way.
- All AI regions go in one request carrying the whole picture and one mask, so
  the model sees the context around every hole and it costs one call rather than
  one per area.
- Failure degrades rather than blocking: an unconfigured, unreachable or unhappy
  model means those regions are filled locally, exactly as they would have been
  without a model. A reply whose dimensions differ from the original is refused,
  since every other rule is expressed in fractions of the picture.

### Fixed

- **Sharing something again reopened the old item instead of making a new one.**
  The duplicate check matched any item that was not FAILED, so a repeated share
  — a 9GAG repost, or the same post shared twice — folded into whatever already
  held those bytes, including posts that had already gone out. It now folds only
  into an unsent draft. Re-sharing a meme you already posted starts a fresh
  draft, as it should.
- The trim step was offered for images fetched from a link. Those are already
  exactly the picture, and the screenshot detector proposed a crop through the
  middle of the meme. Trimming is now offered for screenshots only.

## [0.4.0] — 2026-09-17

### Added

- **Clean up**: draw over anything that should go and choose what happens
  there — fill in, crop away, blur or pixelate. The treatment belongs to each
  area, not to the profile, because the kind of artefact varies as much as its
  position.
- **Cleanup profiles.** Tick *Remember* and the areas are saved against a named
  profile, so the next screenshot from the same place needs no drawing. Profiles
  are data, editable in Settings: when a layout moves, adjust the rule instead of
  waiting for an update. Marking a profile default applies it on its own to
  shares that do not stop for input; leaving none default means nothing ever
  happens unasked.
- **In-app placeholder reference** behind the info icon on the post text field,
  and from the template editor. Lists every placeholder, says when each is
  empty, and explains that a line whose placeholders all came back empty is
  dropped whole.

### Fixed

- **Crop handles could not be dragged**, only nudged a step at a time. The
  gesture detector was keyed on the crop rectangle, so changing the crop
  restarted the detector and cancelled the drag in progress. Handles now follow
  the finger.
- A resolved 9GAG animation was uploaded with a `.jpg` filename whatever it
  actually was. Instances key off the filename as well as the content type.
- Trim and Clean up are hidden for video, since both decode a still.

### Changed

- Database schema version 3, adding cleanup profiles and their rules, with a
  migration and tests covering 1→2, 2→3 and the whole path 1→3.
- *Undo trim* is now *Undo edits*: it reverts trimming and cleanup alike, back
  to exactly what was shared.

## [0.3.0] — 2026-09-17

### Added

- **Shared 9GAG links resolve to the image.** Share a `9gag.com/gag/…` link on
  its own and the picture is fetched for you — no screenshot, nothing to trim,
  and at the source's own quality instead of a re-encoded screen grab.
  Animated posts come across as the video rather than a still frame.
- A `LinkResolver` seam beside the existing `AltTextProvider` one, so other
  services can be added as single classes. Resolution runs *after* the item is
  persisted and every failure is a no-op that leaves the item with its link, so
  an unsupported host, a service declining or a failed download all just mean
  the screenshot flow works as before.
- A resolved post's title feeds the `{caption}` placeholder. It fills only when
  the body is still exactly the template's own output, so hand-edited text is
  never overwritten.
- Setting: **Fetch images from shared links**.

### Fixed

- A resolved animation attached correctly but previewed as a blank box; Coil's
  video decoder is now registered.
- `MediaFetcher` read downloads with `InputStream.readNBytes`, which is API 33
  against a minSdk of 26 and would have crashed on older devices.

### Notes

- The resolver uses 9GAG's post endpoint rather than the page's `og:image`.
  `og:image` is the more obviously public surface and was the original plan, but
  for an animated post it returns a still frame and the page carries no
  `og:video` — so nothing would indicate the animation had been lost. Silent
  degradation is the one failure mode this project refuses.
- Instagram publishes nothing fetchable, for public and private accounts alike.
  Its shares are unaffected and still go through the screenshot path.

## [0.2.0] — 2026-09-17

### Added

- **Screenshots are trimmed in the app**, so cropping no longer means a trip
  through a photo editor. A feed screenshot is a stack of horizontal bands, and
  the picture is the tallest run of rows that are largely not the background
  colour.
- The detection is a heuristic and is never trusted blindly: Compose mode shows
  the proposal with draggable corners, and the modes that do not stop for input
  apply it only above a confidence threshold.
- The untouched screenshot is kept, so **Undo trim** restores it and re-trimming
  works from the original rather than cutting into a previous crop.
- Setting: **Trim screenshots automatically**.

### Changed

- Database schema version 2, adding `Item.originalMediaPath`, with a migration
  that preserves existing drafts.

## [0.1.2] — 2026-09-17

### Added

- **An Instagram permalink pairs with its screenshot.** A share supplying
  exactly the half a recent draft is missing joins that draft instead of
  starting its own, in either order, so one post carries both the image and its
  attribution instead of leaving two drafts to reconcile by hand.
- Ingest now reports what it did: a permalink on its own previously produced a
  silent "Saved to the inbox" with no hint that the post had no image.

### Changed

- `SPEC.md` corrected on Instagram link resolution. Meta made public-post oEmbed
  tokenless in June 2026, so the App Review objection no longer holds — but the
  response omits `thumbnail_url`, `author_name` and `title`, so it still carries
  neither image nor caption. Also records why automatic screenshot capture
  cannot work: the share flow puts our own activity in the foreground, so
  Instagram is gone before any of our code runs.

## [0.1.1] — 2026-09-17

### Fixed

- **Sharing failed on every device in 0.1.0.** The template renderer built its
  placeholder pattern with an unmatched `}`. Android implements
  `java.util.regex` over ICU, which rejects that, while the OpenJDK engine the
  unit tests run on accepts it — so it passed on the host and threw on a phone.
  Because the pattern is a field initialiser, the throw took the whole class
  initialiser with it and no share could be ingested at all.
- The share receiver logged only `error.message`, which for a classloader error
  is the mangled class name and nothing else. It now logs the throwable and
  reports the root cause's type.

### Added

- Licensed under **GPL-3.0-or-later**, with the full text, per-file notices and
  a dependency audit in the README. GPLv2 is not available to this project:
  of the 192 modules inside the APK, 191 are Apache-2.0, which is incompatible
  with GPLv2 but compatible with GPLv3.
- An instrumented test for the template renderer. A host-side unit test
  structurally cannot catch the regex bug above.

## [0.1.0] — 2026-09-17

Initial release. **Superseded — this build cannot ingest any share**; see 0.1.1.

### Added

- Share-sheet entry points for Post now, Compose and Save for later, published
  as Sharing Shortcuts.
- Room-backed inbox, Compose editor and settings.
- Mastodon OAuth, media upload with readiness polling, and status creation with
  an idempotency key derived from the item id.
- Templates with `{link}`, `{tags}` and `{date}` placeholders.
- `AltTextProvider` with none, static and vision implementations.
- GitHub Actions release pipeline producing an Obtainium-installable APK.

[0.8.0]: https://github.com/merloto9/fediferry/releases/tag/v0.8.0
[0.7.0]: https://github.com/merloto9/fediferry/releases/tag/v0.7.0
[0.6.0]: https://github.com/merloto9/fediferry/releases/tag/v0.6.0
[0.5.1]: https://github.com/merloto9/fediferry/releases/tag/v0.5.1
[0.5.0]: https://github.com/merloto9/fediferry/releases/tag/v0.5.0
[0.4.0]: https://github.com/merloto9/fediferry/releases/tag/v0.4.0
[0.3.0]: https://github.com/merloto9/fediferry/releases/tag/v0.3.0
[0.2.0]: https://github.com/merloto9/fediferry/releases/tag/v0.2.0
[0.1.2]: https://github.com/merloto9/fediferry/releases/tag/v0.1.2
[0.1.1]: https://github.com/merloto9/fediferry/releases/tag/v0.1.1
[0.1.0]: https://github.com/merloto9/fediferry/releases/tag/v0.1.0

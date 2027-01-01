# Mastodon meme sharer — specification

## Problem

Sharing a meme from Instagram to Mastodon currently means: screenshot, open a
Mastodon client, start a post, attach the image, write alt text, write a caption,
post. This app collapses that into a share-sheet tap, with three levels of control
depending on how much you care about the particular post.

## What Instagram actually gives us

Tapping share on an Instagram post fires `ACTION_SEND` with `text/plain`
containing a permalink (`instagram.com/p/…`). That is the entire payload. No
image, no caption, no author handle.

Approaches that were considered and rejected:

- **Scraping the permalink for caption + image URL.** The permalink returns a
  contentless JS shell to unauthenticated clients — no `og:image`, no `og:title`,
  no caption, for public and private accounts alike. Only the web app's own
  static assets appear in the markup. Getting at the media needs a TLS-level
  impersonating client, which breaks silently in production with no signal to
  the user, and violates Instagram's terms.
- **Official oEmbed.** *Re-tested 2026-09-17, and the original objection no
  longer holds:* Meta made public-post oEmbed tokenless in June 2026, so no app,
  `oembed_read` permission or App Review is needed, and it cleanly distinguishes
  a public post (`200`) from anything else (`OAuthException` code 24). It is
  still no use here, for a different reason — the response carries only
  `version`, `provider_name`, `provider_url`, `type`, `width` and `html`. Meta
  stripped `thumbnail_url`, `author_name` and `title`, and the `html` is a
  placeholder blockquote whose entire visible text is "View this post on
  Instagram". There is no image and no caption in it.
- **Private mobile API.** Violates Instagram's terms, risks account termination,
  breaks on their release cadence.
- **Accessibility service reading the screen.** Invasive, Play Store policy
  hostile, fragile against UI changes.
- **Capturing the screenshot automatically.** Structurally impossible in the
  share flow: tapping Share brings our activity to the foreground, so Instagram
  is already gone by the time any of our code runs, and a `MediaProjection`
  capture would photograph our own UI. Capturing earlier needs a separate
  trigger while Instagram is still on screen — a Quick Settings tile or a
  bubble — which costs a per-session consent dialog, a `mediaProjection`
  foreground service and a persistent recording indicator, to save no taps at
  all over pressing the screenshot combination.

The image therefore comes from a **user-taken screenshot**, shared as `image/*`.
Android 13+ offers crop directly from the screenshot notification, so this is two
taps. The permalink can optionally be shared alongside for attribution.

### Resolving a shared link

Some services publish the media behind a permalink; Instagram does not. A
`LinkResolver` turns a link-only share into an attachment where that is
possible, and the screenshot path stays the fallback everywhere else.

`NineGagResolver` uses 9GAG's own post endpoint rather than the page's Open
Graph tags. `og:image` is the more obviously public surface and is used nowhere
here for one reason: for an animated post it returns a *still frame*, and the
page carries no `og:video`, so nothing indicates the animation was lost. The
endpoint reports the post type and links the mp4, so a GIF meme stays a GIF.

`PinterestResolver` reads the pin page's Open Graph tags instead — the surface
Pinterest publishes for link previews — and needs no account, since a public pin
answers an anonymous request. `og:image` serves a 736-pixel copy, so the
`originals/` URL is used when the page names one; guessing at it is not worth a
wrong request. Video pins are declined rather than resolved, for the same reason
the 9GAG resolver reaches past `og:image`: a cover frame posted as if it were
the post is a silent loss.

`RedditResolver` reads the post's embed page on `embed.reddit.com`, the surface
Reddit publishes for showing posts on other sites. Its JSON API answers
anonymous requests with a 403 and its ordinary pages with a JavaScript challenge
meant to keep programs out; neither is worked around. A `/s/` share link is
followed only as far as its redirect. The embed page renders only at the post's
own subreddit, so a link without one is looked up at a placeholder first, whose
error page names the real address. Galleries show previews only; the original
shares their media id and is used once a HEAD request confirms it. Videos use
the packaged mp4, because the bare `v.redd.it` stream has no sound.

### Browsing a source

A module whose platform can be browsed implements `SourceFeed`: recognise what
the user typed, check it is there, and hand out a page of posts. Everything
comes back as a `FeedPost` with its pictures, its permalink and the raw fields
its `ContentSource` declares. The Sources space knows nothing else of a
platform. `FeedReader` mixes the followed feeds by turns, because their own
orders do not compare, and one that fails never stops the others.

A `FeedQuery` narrows the feed down by words, hashtag and time. `search` lets a
platform look through all its posts; without one, or when a server refuses it,
`FeedReader` filters the pages itself. It pauses after a few pages without a
match instead of reading a feed to its beginning. With a time set, feeds are
read newest first, so reading ends where older posts begin. Which feeds are
hidden is this phone's own setting and is not synced.

`LemmyFeed` asks the community's home server, over its public API and without
an account. Reddit has no such feed: it ended RSS in November 2026, refuses
anonymous JSON and is closing its API, so a subreddit opens in a Custom Tab (`SourcePages`).
Its button hands `BrowserPickActivity` the address in view, and a post's goes on
as an ordinary share. The embed page is not turned into a feed.

Followed feeds sync between a project's phones as the settings kind `feed`;
YouTube channels stay under `source`, which 0.26 and older read and where they
would fail on any other platform.

### When a link is resolved

Resolution runs after the item is persisted, never before — the store is still
written first — and every failure is a no-op that leaves the item with its link.
No resolver for the host, the service declining, the download failing: all of
them simply mean the user screenshots as before. A resolver returns the post's
raw fields, named as its `ContentSource` declares them; what they mean for a
post is the user's placeholder mappings' business, never the resolver's.

### Diagnostics

Anything that fails quietly — a resolver declining, a post retrying, a share
arriving malformed — is invisible once the moment has passed. An opt-in log
records those events to app-private storage and can be handed to a messenger
from Settings.

It records events, never content. Tokens and post bodies are barred by project
rule, so callers pass neither and the logger scrubs the shapes that leak anyway;
a link reaches the log as its host alone. Off by default, one rotation kept, a
quarter of a megabyte each.

### Trimming the screenshot

A screenshot is the whole screen, and the post wants only the picture. Rather
than sending the user out to a photo editor, `ScreenshotCropper` finds the
picture itself: a feed screenshot is a stack of horizontal bands, and every band
that is not the picture is mostly flat app background with sparse text on it, so
the picture is the tallest run of rows that are largely *not* the background
colour.

It is a heuristic, so it is never trusted blindly. It reports a confidence and
returns nothing rather than guessing. Compose mode shows the proposal with
draggable corners for approval; the two modes that do not stop for input apply it
only above a confidence threshold, and only when `Settings.autoCrop` is on. The
untouched screenshot is kept in `Item.originalMediaPath` either way, so the
editor can always put it back, and re-cropping works from the original rather
than cutting into a previous crop.

Detection runs on a downscaled copy — the band layout does not depend on
resolution — and the result is scaled back up, so the crop itself is lossless.
The crop rectangle is held as fractions of the image, never as view pixels: the
displayed bitmap is whatever size the image loader decided on, and measuring
against that silently shifts the crop.

### Pairing the two halves

Attribution needs two shares — the permalink from Instagram, then the
screenshot — and left alone that produces two unrelated drafts to reconcile by
hand. Instead, a share that supplies exactly the half a recent draft is missing
joins that draft rather than starting its own: a screenshot with no link of its
own adopts the newest link-only draft, and a link with no image adopts the newest
image-only draft. The window is `ItemRepository.PAIRING_WINDOW_MS`.

Only a share carrying precisely one half ever pairs. One carrying both is
self-contained and stands alone, which keeps the rule unambiguous. Pairing a link
into an existing draft re-renders its body so `{link}` resolves — but only when
the body still matches the template's own link-less output, so hand-edited text
is never overwritten.

## Workflows

### 1. Post now
No decisions after the share. Image is ingested, the selected template produces
the post text, alt text is resolved (static string or vision-model call), and the
post is enqueued. A notification with an **Undo** action holds the worker for five
seconds.

Fully automatable because nothing in this path depends on Instagram. Latency from
an alt-text API call is invisible since the worker is async.

### 2. Compose
Opens an editor prefilled from the template with the image preview. User can edit
text, regenerate or rewrite alt text, set visibility and content warning, then
send. Target: under ten seconds.

### 3. Save for later
Persists as a draft and stops. User opens the app later, browses the inbox grid,
edits and posts items individually or has Mastodon schedule them. This is the
workflow that matches actual meme-consumption behaviour — save six while
scrolling, post them over the following days rather than flooding a timeline.

## Data model

```kotlin
@Entity
data class Item(
    @PrimaryKey val id: String,
    val mediaPath: String?,      // app-private file
    val mediaHash: String?,      // dedupe
    val mimeType: String?,
    val sourceUrl: String?,      // Instagram permalink, if shared
    val bodyText: String,        // rendered from template
    val altText: String?,
    val contentWarning: String?,
    val visibility: Visibility,  // PUBLIC, UNLISTED, PRIVATE, DIRECT
    val templateId: String,
    val status: Status,          // DRAFT, QUEUED, POSTING, POSTED, FAILED
    val failureReason: String?,
    val createdAt: Instant,
    val postedAt: Instant?,
    val statusUrl: String?,      // resulting Mastodon post
)
```

Failed auto-posts land in the inbox as `FAILED` and can be retried with one tap.
This is why workflow 1 still writes to the store: it makes the zero-touch path
recoverable instead of silently lossy.

## Projects and channels

A **project** is where posts are made and published. It lives on the phone
("This phone") or on a FediFerry server, shared by several phones; that is
the only difference between the two, and the app shows the same screens for
both through one interface (`PostBackend`: `PhoneBackend`, `ServerBackend`).
Placeholders, hashtags and the sharing options belong to the project.

A **channel** is a destination of a project: exactly one fediverse account
(it may be connected after the channel is set up), what its instance takes
(`PlatformLimits`), and how posts there start (`PostSettings`, which replaced
per-post templates). A project has any number of channels; every post goes to
one of them, every schedule belongs to one. There is no cross-posting.

A channel's **platform** (`Platform`: Mastodon, Pixelfed, …) is detected from
the instance's nodeinfo when an account is connected. Each platform knows its
usual limits; only supported ones can be connected, and only Mastodon is so
far. The instance's own limits are read where its API offers them.

On the phone, a post planned for later is handed to Mastodon at once with
`scheduled_at`; from then on Mastodon holds it, and Publishing reads it from
Mastodon's queue. A post planned for now is sent from the phone after the undo
window. Either way it leaves the phone's store once Mastodon has it.

## Templates

*Superseded by channels' post settings (see above); the rules below describe
what a channel's settings hold.*


A template is a named bundle of: body text with placeholders, default visibility,
default content warning, alt-text mode, and tag set.

Placeholders come in two layers, kept apart because a field that is the post on
one service is boilerplate on another:

- **Built in:** `{link}`, `{date}`.
- **User-defined** (`PlaceholderKey`): a name plus one recipe per
  `ContentSource`, in the same brace syntax, over that source's raw fields. The
  item stores its source and fields, so the body can be re-rendered — on a
  template switch, or once a link resolves — without fetching again.
- **Reserved `{tags}`:** a `PlaceholderKey` that always exists and cannot be
  renamed or deleted. It resolves in two steps. Writing a draft leaves `{tags}`
  in the body; the item stores its own hashtag selection — the template's picks
  plus whatever the source's `{tags}` recipe yields, split into hashtags — and
  `PostWorker` substitutes it at send time (`TemplateEngine.finish`), touching
  nothing else. Drafts from before this have no selection and post their text
  as written.

Hashtags come from one list (`hashtags` table). A template's `tags` column
holds its picks from that list.

Each source is a module under `module/<name>/` implementing `SourceModule`:
its resolver or client, the fields it sends, the links it recognises, and the
default recipes that seed a fresh install. `Modules` is the registry;
`ContentSource` is only the stable id items and templates store.

A template lists the sources it does *not* read (`excludedSources`), so a
source added later is on everywhere by default. For an excluded source, a
screenshot, or a source with no recipe, a user-defined placeholder is empty.
Every user-defined placeholder is best-effort: it must degrade to the empty
string, and no downstream code may assume it resolved. `{caption}` is seeded
with the old built-in behaviour, except for Pinterest, whose fields are too
often stock text to prefill a post with.

Example:

```
{tags}

via {link}
```

## Alt text

```kotlin
interface AltTextProvider {
    suspend fun describe(image: ByteArray, mimeType: String): Result<String>
}
```

Implementations: `StaticAltTextProvider` (returns a configured constant),
`VisionAltTextProvider` (calls a configured vision endpoint), `NoAltTextProvider`.
Selected per template. A failure never blocks the post — it posts without alt text
and flags the item so the user can fill it in afterwards.

## Mastodon integration

- **Registration**: `POST /api/v1/apps` on first connect to the user's instance,
  storing `client_id` / `client_secret` per instance.
- **Auth**: OAuth 2 authorization code via Custom Tab, redirect to an app scheme.
  Scopes: `write:statuses write:media`. Token in EncryptedSharedPreferences.
- **Media**: `POST /api/v2/media` with the image and `description`. May return
  `202`; poll `GET /api/v1/media/:id` until `200` before creating the status.
- **Status**: `POST /api/v1/statuses` with `media_ids`, `status`, `visibility`,
  `spoiler_text`, and an `Idempotency-Key` header derived from the item id so
  retries cannot double-post.

Multi-account support: the account is a field on the item, chosen per template.

## Sharing Shortcuts

Three dynamic shortcuts published via `ShortcutManagerCompat`, each with a
`ShortcutInfoCompat` carrying a category matched by the intent filter. They appear
in the direct-share row of Instagram's share sheet, so the workflow is selected at
share time rather than in settings.

Declare intent filters for `image/*` and `text/plain` on both `ACTION_SEND` and
`ACTION_SEND_MULTIPLE`.

## Screens

- **Inbox** — grid of drafts and failures, multi-select, bulk post, reorder.
- **Editor** — the picture first, as large as the screen takes it; below it body
  text, hashtags, alt text with regenerate, channel, visibility and CW. *Ready*
  stays in reach with what is still missing.
- **Settings** — accounts, templates, alt-text provider config, default undo delay.

## Open questions for implementation

- Scheduled posting: decided — Mastodon's `scheduled_at`. The app keeps no
  schedule; the Queue screen reads `GET /api/v1/scheduled_statuses` live.
- Posted items as history: decided — not kept. A post and its pictures are
  deleted once Mastodon has it, on the phone and on the server alike, and
  Publishing reads the latest posts back from the channels live
  (`GET /api/v1/published`). With a server a post moves through three stages
  only — Drafts > Review > Publishing; there is no library of collected
  pictures, and a share becomes a draft directly.
- Video support — Mastodon accepts it, screenshots don't produce it, but a shared
  screen recording would work.

# FediFerry

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3%20or%20later-blue.svg)](LICENSE)

Share a meme screenshot into Mastodon with one tap. See [SPEC.md](SPEC.md) for
the design rationale and [CLAUDE.md](CLAUDE.md) for the constraints.

The app works on its own, or with a [server](server/README.md) that takes a
project's posts through drafts, review and publishing for several phones to
work on together. A post is kept only until it is out.

> **Updating from FediFerry 0.21 or earlier** keeps everything: accounts become
> channels, the inbox moves to Review, and stacks become review folders.

## Install

Add this repository in [Obtainium](https://github.com/ImranR98/Obtainium):

```
https://github.com/merloto9/fediferry
```

Obtainium reads the latest GitHub release, installs the attached `.apk`, and
offers each later release as an in-place update.

> Releases are signed with a private **release key**, rotated from the
> repository's pinned debug key (`keystore/debug.keystore`) that signed every
> earlier release. The debug key is public, so it vouches for the release key
> once and is then no longer accepted on its own — see *Release signing* below.

### Nightly

*FediFerry Nightly* has the features that still need testing. It installs next
to the release as an app of its own, with its own drafts and accounts. In
Obtainium, add the same repository a second time with these options:

- *Include prereleases*: on
- *Filter release titles by regular expression*: `^FediFerry Nightly`

With a FediFerry server, connect it to one running the `:main` image and a
project for testing, not the one you post from: a nightly really posts.

### Server

GitHub builds the server image for amd64 and arm64 and publishes it as
`ghcr.io/merloto9/fediferry-server`:

```sh
docker compose -f server/docker-compose.yml pull
docker compose -f server/docker-compose.yml up -d
docker compose -f server/docker-compose.yml exec fediferry /opt/fediferry/bin/fediferry project create "Memes"
```

The last command prints the project token the app asks for under *Settings →
FediFerry server*. [server/README.md](server/README.md) covers ports, the
reverse proxy and running it without Docker.

## First run

1. **Settings → Mastodon account**: enter your instance host (`mastodon.social`) and
   tap Connect. A Custom Tab opens the instance's OAuth page; approving it
   returns to the app. The app registers itself per instance on first connect.
2. **Settings → Templates**: edit the seeded `Meme` template. `{link}` and
   `{date}` are built in, `{tags}` becomes the post's hashtags, and any
   placeholder defined under *Settings → Placeholders* works too. A placeholder with nothing to fill it resolves to
   an empty string and its whole line is dropped, so `{tags}\n\nvia {link}`
   does not post a dangling "via".
3. Screenshot something, share it, and pick one of the three targets.

| Target         | What it does                                       |
|----------------|----------------------------------------------------|
| Post now       | Applies the template and sends, after an undo delay |
| Compose        | Opens the editor prefilled                          |
| Save for later | Keeps it in the inbox as a draft                    |

Instagram's share sheet only ever sends a permalink (`text/plain`) — never the
image and never the caption. That is Instagram's limit, not a bug here: no
sanctioned endpoint returns the media, for public or private accounts (the
reasoning and the tests behind it are in [SPEC.md](SPEC.md)).

So getting an image *and* its attribution into one post takes two shares, in
either order:

1. Share the post from Instagram — you get a draft with the link and no image,
   and the app says so.
2. Screenshot it and share that — the screenshot **joins the draft you just
   made** instead of starting a second one.

You end up with one post carrying both. Only a share supplying exactly the half
that is missing gets joined, and only within ten minutes; a share carrying both
an image and a link stands on its own. If you have already edited a draft's text
by hand, pairing leaves your wording alone.

### Stacks in the inbox

Put posts on stacks while they wait — "To research", "For the weekend",
"Ready to post". Make one with the folder button at the top of the inbox;
long-press posts and choose *Move to stack*, or pick the stack in the editor
under *Stack*. Shares arrive in *New*, on no stack. Each stack folds open and
shut, and its menu renames it or deletes it — its posts go back to New, none
is lost.

A way to use them: edit what's in New, move it to *Ready to post* when it's
done, and post or schedule from there without wondering what still needs
doing. Posts go out one at a time; there is no "post all".

### Scheduling and the Queue

Long-press one post in the inbox and tap the clock to have Mastodon publish
it later. Pick a day and a time at least ten minutes away (Mastodon needs
five; the picture uploads first). FediFerry uploads the post straight away,
with the time, using Mastodon's own scheduling (`scheduled_at`). From then on
**Mastodon holds the post and the schedule** — FediFerry keeps no copy of
either, and need not be open, or even installed, when the post goes out. The
post leaves the inbox once Mastodon has it.

The **Queue** tab, between Inbox and Sources, reads the scheduled posts from
each connected account every time you open it. Tap a post to see all of it —
its pictures (tap one for full screen), alt text, text, content warning,
visibility, account and the exact date and time it goes out. Change a post's time or cancel
it from its menu; both go straight to the server. Mastodon cannot change a
scheduled post's text or picture, so to edit one, choose *Make a draft*: its
text, hashtags, content warning, visibility, picture and alt text are copied
into a new inbox draft, and you choose whether the scheduled post is cancelled
or stays. It is only cancelled once the draft has been made.

Reading the queue needs permission to read your posts (`read:statuses`),
which FediFerry only asks for since 0.19. An account connected earlier shows
*Reconnect* in the Queue; scheduling itself works without it. Mastodon allows
up to 300 scheduled posts, and 25 on one day.

### Settings

Settings opens on an overview, grouped by what you are doing. Each entry says
what it is set to right now and opens a page of its own:

| Group | Page | What is there |
|---|---|---|
| Account | Mastodon account | Connect, disconnect, pick the default |
| Posts | Templates | Topics: body, hashtags, sources, visibility, alt text |
| | Hashtags | The one list templates pick from |
| | Placeholders | Your placeholders; what fills them is under *Sources → Manage sources* |
| | Sharing & posting | Undo window, fetching from links, trimming, clean-up of old posts |
| Pictures | Image clean-up | Clean-up profiles, and the models behind *Erase with AI* |
| | Alt text | The models that describe pictures |
| App | Appearance | Theme, colours, contrast |
| | Diagnostics | The optional log |

### Sharing from 9GAG

Share a 9GAG link on its own and the image is fetched for you — no screenshot,
no trimming, and at the original quality rather than a re-encoded screen grab.
Animated posts come across as the video, not a still frame.

The post's title fills `{caption}`, so a template like
`{caption}\n\n{tags}\n\nvia {link}` carries it over. As always the placeholder
degrades to nothing when it cannot be resolved. 9GAG also sends the post's
hashtags, section, author and its own image description, for placeholders of
your own — see [Placeholders](#placeholders).

Turn this off with *Settings → Sharing & posting → Fetch images from shared links*. Instagram
publishes nothing fetchable, so its shares are unaffected either way.

### Sharing from Pinterest

Share a pin — the share sheet's `pin.it` link or the full pin URL — and the
picture is fetched the same way, at the size Pinterest keeps rather than the
preview copy. No Pinterest account is involved: a public pin answers an
anonymous request, and the app never asks you to sign in to one.

`{caption}` stays empty for pins: a pin's title and description are too often
Pinterest's own stock text. Both are still available — minus the keyword tail
Pinterest appends for search engines — to map into a placeholder yourself.

Video pins are left alone. Their preview image is a cover frame, and posting a
still of a video without saying so is worse than asking you to screenshot it, so
the share falls back to the screenshot path.

A shared pin link names who shared it: the app's `pin.it` link leads to an
address carrying the sender's Pinterest user id and an invite code. FediFerry
replaces it with the plain `pinterest.com/pin/<id>/` address, after checking
that address still shows the same pin. If it can't confirm that, it keeps the
link as shared and says so — at share time and in the editor, which offers to
take the link out of the post.

Bear in mind a pin is usually itself someone's repost, so `via {link}` credits
whoever pinned it rather than whoever made it.

### Sharing from Reddit

Share a post from the Reddit app — its `/s/` share link, a full post URL or a
`redd.it` link — and what it carries is fetched instead of waiting for a
screenshot. No Reddit account is involved.

- A picture arrives as the original upload.
- A gallery attaches its first picture; a post holds one.
- A GIF arrives as the video Reddit converts it to, still animated and a
  fraction of the size.
- A video arrives with its sound, as the copy Reddit packages for downloading.
  One without such a copy is left for a screenshot rather than posted silent.
- Text and link posts have nothing to attach and take the screenshot path.

The post's title fills `{caption}`, and its subreddit is available to map.

The Reddit app's share links are made per share — a `/s/` short link, or a
permalink with `share_id` and `utm_` tags. They show no name, but Reddit ties
them to the account that shared them. FediFerry posts the plain permalink
instead, once Reddit's embed page confirms it is the same post, and warns you
if it can't. Plain permalinks and `redd.it` links carry nothing and stay as
they are.

Links look longer than the short ones, but that costs nothing on Mastodon:
every link counts as 23 characters, whatever its length, and is shown
shortened in the post. A short `pin.it` link can't be kept, as its code is
what carries the sharer.

### Placeholders

Two things are kept apart. A **template** is a topic: the hashtags it ticks,
its visibility and alt-text setting, and a body that says how a post is laid
out. A **placeholder** such as `{caption}` says what text goes into that layout.

*Settings → Placeholders* holds the names. What each one says is set per source
under *Sources → Manage sources*, where every source the app can fetch from has
a card of its own: what you follow there, what it recognises, the fields it sends, and one small recipe
per placeholder written with those fields — `{title}` for 9GAG,
`r/{subreddit}: {title}` for Reddit, nothing at all for Pinterest. A source
with no recipe leaves the placeholder empty, and an empty placeholder drops its
line from the post.

A template can also untick sources under *Fill placeholders from*: for posts
from those, its placeholders stay empty while its hashtags and link still apply.

`{caption}` comes predefined with what it has always meant — the title on 9GAG
and Reddit, the post text on YouTube — and nothing on Pinterest. Change it,
delete it, or add others.

### Appearance

*Settings → Appearance* sets the theme (follow the phone, light or dark), the
colours (FediFerry's own green, or your wallpaper's on Android 12+) and the
contrast (follow Android 14+'s contrast setting, standard, or high). The app's
own colours are checked so every text stands out from what it sits on: at least
4.5:1, or 7:1 in high contrast. Red is used for warnings only — a wallpaper
colour that comes out red is swapped for the app's own.

### Language

FediFerry's screens come in English and German. *Settings → Language* picks
one, or follows the phone's language (the default); anything not yet
translated shows in English. On Android 13+ the same choice is also under
Android's *Settings → Apps → FediFerry → Language*. Your posts, templates and
hashtags stay exactly as you wrote them.

To add a language: put its strings in `app/src/main/res/values-<tag>/` (one
file per area, mirroring `values/strings_*.xml`) and add the tag to
`AppLocale.SUPPORTED` in `i18n/AppLocale.kt`. The Settings list, each
language's own name and Android's per-app language screen follow from that;
lint's MissingTranslation check names any string still missing.

### Hashtags

*Settings → Hashtags* keeps one list for everything, in alphabetical order;
each template ticks the ones its topic uses. In the editor a post's hashtags
stand above the text: tap one to take it out, or *Add* for more. That opens a
sheet of fixed height with the picked ones on top, a search, and pages to swipe
through:

| Page | What it offers | From |
|---|---|---|
| For you | the best of the next three; of the active ones only your own. Then the ones you use most | |
| Goes with | often used together with the picked ones | the channel's own posts of the last 90 days, or of the last year with fewer than ten in that time |
| Does well | their posts usually got clearly more than others | the same |
| Active now | the instance's trends, and how much your own are used | the channel's instance |
| From the picture | what an alt-text model suggests, only when you ask it to | the picture and your hashtag list, sent to that model |
| Mine | the whole list, and every hashtag used without being on it | Settings, the count of sent posts, your posts |
| Source | the source's own hashtags | only for posts that came from one |

*Goes with* and *Does well* (`HashtagAdvice`) need at least ten posts on the
channel, which are normally read once a day, when the app opens. They show what went together, not
what caused it, so nothing is ticked by itself. The search goes through *Mine*
at once, offline too; from two letters on it also asks the instance. Both the
search and *Active now* go out without your account's token, unless the
instance only answers its members. A page that cannot be filled says why, and
the rest keeps working.

`{tags}` is reserved: it cannot be renamed or deleted, and it is filled only
when the post is sent. Until then the editor shows `{tags}` itself, with a line
underneath saying what it will become, so the hashtags stay changeable to the
last moment — and a `{tags}` typed anywhere in the text works too. Its recipe
under each source module adds that source's own hashtags: set 9GAG's to
`{hashtags}` and a post's 9GAG tags arrive ticked beside the template's.
*Add the source's hashtags* decides whether they join: on the template for its
posts by default, and on the picker's Source page for one post.

### Sources

The **Sources** space shows what you follow as one feed: everything mixed, or
only the sources you pick, large or as tiles. Search for words or `#tags`, or
narrow it down by time and by the posts' own hashtags. *Manage sources* lists
what you follow with its newest post, hides a source without removing it, and
says what its posts put into a draft. *To draft* opens a post's picture in
the editor, the same one a share or a screenshot reaches. Its link fills
`{link}`, and what the post says fills your placeholders.

- **Lemmy**: add a community as `memes@lemmy.world` or by its link. It is read
  from its own server, without an account. The title fills `{caption}`; text,
  community, author and picture description are available to map.
- **YouTube**: add a channel by handle or URL for its community posts. The
  text fills `{caption}`, and the channel's name is available to map.

- **Reddit**: add a subreddit as `r/memes`. It opens in a browser tab; on a
  post's page, the button at the top makes a draft of it, and the menu keeps it
  without leaving. From there it is the same as sharing the post's link.

Only the subscriptions are stored; posts are fetched fresh each time, and only
those with a picture are shown. YouTube has
no API for community posts, so this reads the channel page's embedded data — the
most fragile part of the app, and the part most likely to need attention if
YouTube changes its pages.

### Trimming

A screenshot includes the whole screen; the post wants the picture. FediFerry
detects the picture and offers the crop itself, so there is no trip through a
photo editor.

- **Compose** shows the proposed crop with draggable corners — approve, adjust,
  take the whole image, or skip.
- **Post now** and **Save for later** apply it silently when the detection is
  confident. Turn that off with *Settings → Trim screenshots automatically*.

The original screenshot is always kept, so **Undo trim** in the editor puts it
back, and re-trimming works from the original rather than cutting into a
previous crop.

### Cleaning up

Some sources overlay things on the picture — a carousel indicator, an audio
badge — and a screenshot catches them. **Clean up** in the editor lets you drag
over anything that should go and pick what happens there:

| Treatment | Good for |
|---|---|
| Fill in | a small badge over a flat area — invisible when it works |
| Crop away | a bar along an edge — costs a little content, never smears |
| Blur / Pixelate | a username or a face you would rather not publish |
| Erase with AI | an overlay sitting on detail, where filling only smears |

Tick **Remember** and the areas are saved to a named profile, so the next
screenshot from the same source needs no drawing. Profiles live in
*Settings → Cleanup profiles*: when a layout moves, or you start screenshotting
somewhere new, you edit the rule yourself rather than wait for an update. The
profile marked default is applied automatically to shares that do not stop for
input; leave none default and nothing happens unasked.

**Erase with AI** hands the marked areas to an image model configured in
*Settings → Image model*. Inpainting has no standard request shape, so the
format is a setting, not a guess: multipart suits the OpenAI images/edits
family, JSON with base64 suits the Stable Diffusion derived servers, and the
mask polarity is selectable too. Leave the endpoint empty and the treatment
falls back to a local fill — an unreachable model costs quality, never a post.

Leaving the endpoint empty is not an error, but it is also not silent: choosing
the treatment says so, and applying it reports that the areas were filled in
locally instead. The prompt on the Clean up screen applies to that image only;
the default lives in Settings.

> The request building and response unpacking are covered by tests, but they
> have not been run against a live paid endpoint. If a service you use disagrees
> with both shapes, that is the thing most likely to need adjusting.

No *local* inpainting is reliably good over busy detail at these sizes — which is why
crop away and blur exist alongside fill, and why every result is previewed
before it is applied. **Undo edits** always restores the original.

### Alt text

Each template picks a mode: *None*, *Fixed text* (a string on the template) or
*Generated* (a request to the model set in *Settings → Alt text*). *Generated*
speaks the OpenAI chat-completions shape, so any compatible server works —
hosted, a gateway, or a local one; Google's Gemini through its OpenAI-compatible
endpoint included. A failure never blocks a post: the item goes out without a
description and is flagged so you can fill it in afterwards.

*Settings → Alt text* and *Settings → Image clean-up* each hold a list of
models, as many as you like, each with its own endpoint, model name and API key;
one is the default. **Test** on a model sends one tiny picture and reports what
came back: whether it works, how long it took, the model the server ran, token
use (thinking included), the rate limits the server announces, and whether the
model is in the server's own model list. In the editor, *Model: … ▾* under the
alt text picks another model for that picture; the Clean up screen has the same
under its AI instruction. API keys are stored encrypted, and never shown again
once saved.

Reasoning models — Gemini 2.5 and 3, OpenAI's o-series — think before they
answer, and the thinking counts against the reply's token limit. The request
leaves room for that, asks once more with more room if the answer was still
cut off, and never uses a description the model had to stop halfway through.
Descriptions are kept within Mastodon's 1500 characters.

### When something goes wrong

*Settings → Diagnostics → Keep a log* records what the app does — a share
arriving, a resolver declining, a post failing and why — to a file inside the
app. **Send log** hands that file to any messenger through the share sheet, so a
problem can be passed on as it happened rather than from memory. **Clear** throws
it away.

It is off by default, holds a quarter of a megabyte before rotating, and records
events rather than content: no access tokens, no post text, and links reduced to
their host.

## Development

### Toolchain

- JDK 21 — `brew install openjdk@21`
- Android SDK command-line tools — `brew install --cask android-commandlinetools`
- SDK packages — `sdkmanager "platform-tools" "platforms;android-37.0" "build-tools;37.0.0"`

Point the build at the SDK, either by exporting `ANDROID_HOME` or by writing
`local.properties` (gitignored):

```properties
sdk.dir=/opt/homebrew/share/android-commandlinetools
```

Everything else comes from the Gradle wrapper. With Homebrew's `openjdk@21`:

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
```

### Build

```sh
./gradlew assembleDebug            # app/build/outputs/apk/dev/fediferry-dev.apk
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleRelease          # minified, unsigned (CI signs it, see Release signing)
```

The debug build uses application ID `app.fediferry.debug` and OAuth scheme
`fediferry-debug`, and shows as *FediFerry Dev*, so it installs alongside a
release build. `NIGHTLY` in `BuildConfig` is on in it, as in a nightly.

The server needs no Android SDK:

```sh
FEDIFERRY_SERVER_ONLY=1 ./gradlew :server:test
docker build -f server/Dockerfile -t fediferry-server .
```

### Layout

At the top level:

```
app/         The Android app
server/      The server (Ktor, SQLite), its Dockerfile and compose files
shared/      What both use: resolvers, Mastodon types, image steps
```

Inside the app:

```
data/        Room entities, DAOs, the media vault, the token store
share/       Share receiver, payload parsing, Sharing Shortcuts
template/    Placeholder rendering
module/      One package per source: resolver or client, fields, default recipes
link/        What every module shares: the resolver contract, the media fetcher
alt/         AltTextProvider and its implementations
mastodon/    OAuth, media upload with readiness polling, status creation
work/        PostWorker, scheduling, the undo notification
ui/          Inbox, editor, settings
```

Every share is persisted before anything acts on it, in all three modes. A
failed auto-post therefore lands in the inbox as `FAILED` and can be retried,
instead of disappearing.

## Releasing

```sh
git tag v0.22.0
git push origin v0.22.0
```

Give the version its section in `CHANGELOG.md` and merge that to `main` first;
the tag has to be on `main`. `.github/workflows/release.yml` then releases the
app and the server together, and publishes nothing unless both pass:

1. It checks the version, which has to be higher than every release before,
   the tag and the changelog entry.
2. It tests, builds and signs the APK, with `versionName` taken from the tag
   and a `versionCode` derived from it (`major*10000 + minor*100 + patch`), and
   updates the last release to it on Android 8 and 14 emulators. Alongside, it
   builds the server image and upgrades the last release's data to it.
3. It publishes the server image as `:<version>`, `:<major>.<minor>` and
   `:latest`, then a GitHub release with `fediferry-<version>.apk` attached,
   which is where Obtainium picks it up.

**Dry run:** started by hand (Actions → Release → *Run workflow*), it does
everything but the last step. Pick the release branch and enter the version to
find problems before there is a tag.

Every push to `main` that may change the server also publishes its image as
`:main` and `:sha-<commit>` (`.github/workflows/server-image.yml`), which the
test server (`server/docker-compose.test.yml`) runs. GitHub makes a new image
private; set the package to public, or `docker login ghcr.io` on the host,
before pulling it.

### Nightly builds

`.github/workflows/nightly.yml` builds `main` every night if the app changed
since the last nightly, or at once when started by hand (Actions → Nightly →
*Run workflow*). It tests the app, updates the last nightly to it on an
emulator and publishes it as a pre-release tagged `nightly-<date>-<time>`
(UTC). The last seven are kept.

Releases come from `main` too, so a feature that is merged but not ready for
one goes behind the flag, which is off in a release:

```kotlin
if (BuildConfig.NIGHTLY) { /* the way into the new feature */ }
```

Once it has proven itself, remove the flag. A database migration cannot hide
behind it: it has to be fit for a release when it is merged, and must not
change once a nightly has shipped it.

Nightlies have a signing key of their own. Create it once:

```sh
keytool -genkeypair -v -keystore nightly.jks -alias fediferry-nightly \
  -storetype PKCS12 -keyalg RSA -keysize 4096 -validity 10950
```

and add it as the repository secrets `NIGHTLY_KEYSTORE_BASE64` (`base64 -w0
nightly.jks`, on a Mac `base64 -i nightly.jks`) and `NIGHTLY_STORE_PASSWORD`.
Without them the workflow fails and publishes nothing.

### Release signing

The release workflow refuses to run without a release key. Generate one once,
then add four repository secrets:

```sh
keytool -genkeypair -v -keystore release.jks -alias fediferry \
  -keyalg RSA -keysize 4096 -validity 10950
base64 -i release.jks | pbcopy
```

| Secret                    | Value                       |
|---------------------------|-----------------------------|
| `RELEASE_KEYSTORE_BASE64` | the base64 blob             |
| `RELEASE_STORE_PASSWORD`  | keystore password           |
| `RELEASE_KEY_ALIAS`       | `fediferry`                 |
| `RELEASE_KEY_PASSWORD`    | key password                |

Gradle builds the release APK unsigned; `scripts/sign-release.sh` signs it.
Every earlier release — and the original FediFerry app — was signed with the
public debug key, so the script uses key rotation (APK Signature Scheme v3):
the debug key vouches for the release key, Android 9 and later update in place
and from then on refuse an APK signed with the debug key alone. Android 8
cannot rotate keys and keeps accepting the debug key's signature; that is the
price of not forcing anyone there to reinstall.

Keep the keystore backed up. Losing it means every user has to uninstall and
reinstall, losing their drafts.

## License

FediFerry is free software: you can redistribute it and/or modify it under the
terms of the **GNU General Public License, version 3 or later**
(`GPL-3.0-or-later`). The full text is in [LICENSE](LICENSE), and every source
file carries the standard header.

    Copyright (C) 2026 Jasper Ramthun

This program is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A
PARTICULAR PURPOSE.

### Why v3 and not v2

Not a preference — a constraint. Every one of the 192 modules that ships inside
the APK is Apache-2.0 except one, which is BSD-3-Clause. Apache-2.0 is
[incompatible with GPLv2](https://www.gnu.org/licenses/license-list.html#apache2)
because its patent-termination and indemnification terms count as "further
restrictions" under GPLv2 §6, but the FSF accepts it as compatible with GPLv3,
which added §7 to allow exactly these additional terms. BSD-3-Clause is
compatible with both. Releasing under GPLv2 would therefore be unlawful for this
dependency set; GPLv3 is the earliest GPL version that works.

## Dependencies

Licenses below are read from each artifact's published POM (walking to the
parent POM where a module declares none). To regenerate after a dependency
change, resolve `releaseRuntimeClasspath` and re-read the POMs — see
`Full transitive set` for the current snapshot.

### Declared directly

| Dependency | Version | License | Used for |
|---|---|---|---|
| `androidx.core:core-ktx` | 1.19.0 | Apache-2.0 | Kotlin extensions on the framework |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.11.0 | Apache-2.0 | Lifecycle-aware coroutine scopes |
| `androidx.lifecycle:lifecycle-viewmodel-compose` | 2.11.0 | Apache-2.0 | ViewModels in Compose |
| `androidx.activity:activity-compose` | 1.13.0 | Apache-2.0 | Compose host activity |
| `androidx.compose:compose-bom` | 2026.09.00 | Apache-2.0 | Compose version alignment |
| `androidx.compose.ui:ui` | 1.12.1 | Apache-2.0 | Compose UI toolkit |
| `androidx.compose.ui:ui-graphics` | 1.12.1 | Apache-2.0 | Compose graphics |
| `androidx.compose.ui:ui-tooling` | 1.12.1 | Apache-2.0 | Compose previews (debug only) |
| `androidx.compose.ui:ui-tooling-preview` | 1.12.1 | Apache-2.0 | Compose preview annotations |
| `androidx.compose.material3:material3` | 1.4.0 | Apache-2.0 | Material 3 components |
| `androidx.compose.material:material-icons-extended` | 1.7.8 | Apache-2.0 | Icon set |
| `androidx.navigation:navigation-compose` | 2.10.1 | Apache-2.0 | Inbox / editor / settings navigation |
| `androidx.room:room-runtime` | 2.8.5 | Apache-2.0 | The local item store |
| `androidx.room:room-ktx` | 2.8.5 | Apache-2.0 | Room coroutine and Flow support |
| `androidx.room:room-compiler` | 2.8.5 | Apache-2.0 | Room code generation (KSP, not shipped) |
| `androidx.work:work-runtime-ktx` | 2.11.2 | Apache-2.0 | PostWorker scheduling and retries |
| `androidx.security:security-crypto` | 1.1.0 | Apache-2.0 | Encrypted access-token storage |
| `androidx.browser:browser` | 1.10.0 | Apache-2.0 | Custom Tab for the OAuth flow |
| `androidx.sharetarget:sharetarget` | 1.2.0 | Apache-2.0 | Sharing Shortcuts on API 26-28 |
| `androidx.datastore:datastore-preferences` | 1.2.1 | Apache-2.0 | Settings storage |
| `com.squareup.okhttp3:okhttp` | 5.5.0 | Apache-2.0 | Mastodon and alt-text HTTP calls |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.11.0 | Apache-2.0 | Mastodon API payloads |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.11.0 | Apache-2.0 | Coroutines |
| `io.coil-kt.coil3:coil-compose` | 3.6.2 | Apache-2.0 | Image thumbnails in the inbox and editor |

### Shipped in the APK

All **192** modules on the release runtime classpath, transitive
dependencies included:

- **Apache-2.0** — 191 modules
- **BSD-3-Clause** — 1 module

Both are GPLv3-compatible, so the combined work may be distributed under
GPL-3.0-or-later.

<details>
<summary>Full transitive set (192 modules)</summary>

**Apache-2.0**

```
androidx.activity:activity-compose:1.13.0
androidx.activity:activity-ktx:1.13.0
androidx.activity:activity:1.13.0
androidx.annotation:annotation-experimental:1.5.0
androidx.annotation:annotation-jvm:1.10.0
androidx.annotation:annotation:1.10.0
androidx.appcompat:appcompat-resources:1.7.1
androidx.arch.core:core-common:2.2.0
androidx.arch.core:core-runtime:2.2.0
androidx.autofill:autofill:1.0.0
androidx.browser:browser:1.10.0
androidx.collection:collection-jvm:1.5.0
androidx.collection:collection-ktx:1.5.0
androidx.collection:collection:1.5.0
androidx.compose.animation:animation-android:1.12.1
androidx.compose.animation:animation-core-android:1.12.1
androidx.compose.animation:animation-core:1.12.1
androidx.compose.animation:animation:1.12.1
androidx.compose.foundation:foundation-android:1.12.1
androidx.compose.foundation:foundation-layout-android:1.12.1
androidx.compose.foundation:foundation-layout:1.12.1
androidx.compose.foundation:foundation:1.12.1
androidx.compose.material3:material3-android:1.4.0
androidx.compose.material3:material3:1.4.0
androidx.compose.material:material-icons-core-android:1.7.8
androidx.compose.material:material-icons-core:1.7.8
androidx.compose.material:material-icons-extended-android:1.7.8
androidx.compose.material:material-icons-extended:1.7.8
androidx.compose.material:material-ripple-android:1.12.1
androidx.compose.material:material-ripple:1.12.1
androidx.compose.runtime:runtime-android:1.12.1
androidx.compose.runtime:runtime-annotation-android:1.12.1
androidx.compose.runtime:runtime-annotation:1.12.1
androidx.compose.runtime:runtime-retain-android:1.12.1
androidx.compose.runtime:runtime-retain:1.12.1
androidx.compose.runtime:runtime-saveable-android:1.12.1
androidx.compose.runtime:runtime-saveable:1.12.1
androidx.compose.runtime:runtime:1.12.1
androidx.compose.ui:ui-android:1.12.1
androidx.compose.ui:ui-geometry-android:1.12.1
androidx.compose.ui:ui-geometry:1.12.1
androidx.compose.ui:ui-graphics-android:1.12.1
androidx.compose.ui:ui-graphics:1.12.1
androidx.compose.ui:ui-text-android:1.12.1
androidx.compose.ui:ui-text:1.12.1
androidx.compose.ui:ui-tooling-preview-android:1.12.1
androidx.compose.ui:ui-tooling-preview:1.12.1
androidx.compose.ui:ui-unit-android:1.12.1
androidx.compose.ui:ui-unit:1.12.1
androidx.compose.ui:ui-util-android:1.12.1
androidx.compose.ui:ui-util:1.12.1
androidx.compose.ui:ui:1.12.1
androidx.compose:compose-bom:2026.09.00
androidx.concurrent:concurrent-futures-ktx:1.1.0
androidx.concurrent:concurrent-futures:1.1.0
androidx.core:core-ktx:1.19.0
androidx.core:core-viewtree:1.0.0
androidx.core:core:1.19.0
androidx.customview:customview-poolingcontainer:1.0.0
androidx.datastore:datastore-android:1.2.1
androidx.datastore:datastore-core-android:1.2.1
androidx.datastore:datastore-core-okio-jvm:1.2.1
androidx.datastore:datastore-core-okio:1.2.1
androidx.datastore:datastore-core:1.2.1
androidx.datastore:datastore-preferences-android:1.2.1
androidx.datastore:datastore-preferences-core-android:1.2.1
androidx.datastore:datastore-preferences-core:1.2.1
androidx.datastore:datastore-preferences-proto:1.2.1
androidx.datastore:datastore-preferences:1.2.1
androidx.datastore:datastore:1.2.1
androidx.emoji2:emoji2:1.4.0
androidx.exifinterface:exifinterface:1.4.2
androidx.graphics:graphics-path:1.0.1
androidx.interpolator:interpolator:1.0.0
androidx.lifecycle:lifecycle-common-java8:2.11.0
androidx.lifecycle:lifecycle-common-jvm:2.11.0
androidx.lifecycle:lifecycle-common:2.11.0
androidx.lifecycle:lifecycle-livedata-core-ktx:2.11.0
androidx.lifecycle:lifecycle-livedata-core:2.11.0
androidx.lifecycle:lifecycle-livedata:2.11.0
androidx.lifecycle:lifecycle-process:2.11.0
androidx.lifecycle:lifecycle-runtime-android:2.11.0
androidx.lifecycle:lifecycle-runtime-compose-android:2.11.0
androidx.lifecycle:lifecycle-runtime-compose:2.11.0
androidx.lifecycle:lifecycle-runtime-ktx-android:2.11.0
androidx.lifecycle:lifecycle-runtime-ktx:2.11.0
androidx.lifecycle:lifecycle-runtime:2.11.0
androidx.lifecycle:lifecycle-service:2.11.0
androidx.lifecycle:lifecycle-viewmodel-android:2.11.0
androidx.lifecycle:lifecycle-viewmodel-compose-android:2.11.0
androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0
androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0
androidx.lifecycle:lifecycle-viewmodel-savedstate-android:2.11.0
androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.0
androidx.lifecycle:lifecycle-viewmodel:2.11.0
androidx.navigation:navigation-common-android:2.10.1
androidx.navigation:navigation-common:2.10.1
androidx.navigation:navigation-compose-android:2.10.1
androidx.navigation:navigation-compose:2.10.1
androidx.navigation:navigation-runtime-android:2.10.1
androidx.navigation:navigation-runtime:2.10.1
androidx.navigationevent:navigationevent-android:1.1.2
androidx.navigationevent:navigationevent-compose-android:1.1.2
androidx.navigationevent:navigationevent-compose:1.1.2
androidx.navigationevent:navigationevent:1.1.2
androidx.profileinstaller:profileinstaller:1.4.1
androidx.room:room-common-jvm:2.8.5
androidx.room:room-common:2.8.5
androidx.room:room-ktx:2.8.5
androidx.room:room-runtime-android:2.8.5
androidx.room:room-runtime:2.8.5
androidx.savedstate:savedstate-android:1.5.0
androidx.savedstate:savedstate-compose-android:1.5.0
androidx.savedstate:savedstate-compose:1.5.0
androidx.savedstate:savedstate-ktx:1.5.0
androidx.savedstate:savedstate:1.5.0
androidx.security:security-crypto:1.1.0
androidx.sharetarget:sharetarget:1.2.0
androidx.sqlite:sqlite-android:2.6.2
androidx.sqlite:sqlite-framework-android:2.6.2
androidx.sqlite:sqlite-framework:2.6.2
androidx.sqlite:sqlite:2.6.2
androidx.startup:startup-runtime:1.2.0
androidx.tracing:tracing-ktx:1.2.0
androidx.tracing:tracing:1.2.0
androidx.vectordrawable:vectordrawable-animated:1.1.0
androidx.vectordrawable:vectordrawable:1.1.0
androidx.versionedparcelable:versionedparcelable:1.1.1
androidx.window:window-core-android:1.5.0
androidx.window:window-core:1.5.0
androidx.window:window:1.5.0
androidx.work:work-runtime-ktx:2.11.2
androidx.work:work-runtime:2.11.2
com.google.accompanist:accompanist-drawablepainter:0.37.3
com.google.code.gson:gson:2.8.9
com.google.crypto.tink:tink-android:1.8.0
com.google.guava:listenablefuture:1.0
com.squareup.okhttp3:okhttp-android:5.5.0
com.squareup.okhttp3:okhttp:5.5.0
com.squareup.okio:okio-jvm:3.18.1
com.squareup.okio:okio:3.18.1
io.coil-kt.coil3:coil-android:3.6.2
io.coil-kt.coil3:coil-compose-android:3.6.2
io.coil-kt.coil3:coil-compose-core-android:3.6.2
io.coil-kt.coil3:coil-compose-core:3.6.2
io.coil-kt.coil3:coil-compose:3.6.2
io.coil-kt.coil3:coil-core-android:3.6.2
io.coil-kt.coil3:coil-core:3.6.2
io.coil-kt.coil3:coil:3.6.2
org.jetbrains.androidx.lifecycle:lifecycle-common:2.9.6
org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.9.6
org.jetbrains.androidx.lifecycle:lifecycle-runtime:2.9.6
org.jetbrains.androidx.savedstate:savedstate-compose:1.3.6
org.jetbrains.androidx.savedstate:savedstate:1.3.6
org.jetbrains.compose.animation:animation-android:1.12.0
org.jetbrains.compose.animation:animation-core-android:1.12.0
org.jetbrains.compose.animation:animation-core:1.12.0
org.jetbrains.compose.animation:animation:1.12.0
org.jetbrains.compose.foundation:foundation-android:1.12.0
org.jetbrains.compose.foundation:foundation-layout-android:1.12.0
org.jetbrains.compose.foundation:foundation-layout:1.12.0
org.jetbrains.compose.foundation:foundation:1.12.0
org.jetbrains.compose.runtime:runtime-android:1.12.0
org.jetbrains.compose.runtime:runtime-saveable-android:1.12.0
org.jetbrains.compose.runtime:runtime-saveable:1.12.0
org.jetbrains.compose.runtime:runtime:1.12.0
org.jetbrains.compose.ui:ui-android:1.12.0
org.jetbrains.compose.ui:ui-geometry-android:1.12.0
org.jetbrains.compose.ui:ui-geometry:1.12.0
org.jetbrains.compose.ui:ui-graphics-android:1.12.0
org.jetbrains.compose.ui:ui-graphics:1.12.0
org.jetbrains.compose.ui:ui-text-android:1.12.0
org.jetbrains.compose.ui:ui-text:1.12.0
org.jetbrains.compose.ui:ui-unit-android:1.12.0
org.jetbrains.compose.ui:ui-unit:1.12.0
org.jetbrains.compose.ui:ui-util-android:1.12.0
org.jetbrains.compose.ui:ui-util:1.12.0
org.jetbrains.compose.ui:ui:1.12.0
org.jetbrains.kotlin:kotlin-stdlib-common:2.4.20
org.jetbrains.kotlin:kotlin-stdlib:2.4.20
org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0
org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.11.0
org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0
org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0
org.jetbrains.kotlinx:kotlinx-serialization-bom:1.11.0
org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.11.0
org.jetbrains.kotlinx:kotlinx-serialization-core:1.11.0
org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.11.0
org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0
org.jetbrains:annotations:23.0.0
org.jspecify:jspecify:1.0.0
```

**BSD-3-Clause**

```
androidx.datastore:datastore-preferences-external-protobuf:1.2.1
```

</details>

### Not distributed

These run on the build machine or in tests and are never packaged into the APK,
so they place no condition on the licence of the released binary:

| Dependency | License | Scope |
|---|---|---|
| `com.android.tools.build:gradle` (AGP) | Apache-2.0 | Build |
| `org.jetbrains.kotlin:kotlin-gradle-plugin` | Apache-2.0 | Build |
| `com.google.devtools.ksp` | Apache-2.0 | Build |
| `androidx.room:room-compiler` | Apache-2.0 | Build (KSP processor) |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | Apache-2.0 | Test |
| `androidx.test.ext:junit`, `androidx.test:runner` | Apache-2.0 | Instrumented test |
| `junit:junit` | **EPL-1.0** | Test |
| `org.hamcrest:hamcrest-core` | BSD-3-Clause | Test (via JUnit) |

JUnit 4 is the one item worth calling out: EPL-1.0 is **not** GPL-compatible.
It is a test-only dependency, never linked into or shipped with the APK, so it
does not affect the distributed work — but it would have to go if test code were
ever distributed as part of a GPL binary.

Hamcrest declares no licence in its POM; BSD-3-Clause above is taken from the
upstream project rather than from published metadata.

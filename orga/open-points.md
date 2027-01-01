# Open points

Missing features, improvements and ideas. A finished one is removed here and
noted in [CHANGELOG.md](../CHANGELOG.md) under *Unreleased*. Bugs go in
[bugs.md](bugs.md).

## Next

- **Reddit in Sources.** Followed subreddits open in a Custom Tab whose button
  hands the open post to FediFerry, like a share. No feed of our own: see
  SPEC.md, *Browsing a source*.
- **Confirm that a post went out.** Without a server, `PhonePublishWorker`
  only notifies when sending finally failed. Show "Posted" with a link to the
  post, or "Scheduled for …".
- **Copy a planned post to a draft.** Taking back a post Mastodon holds always
  cancels it there; there is no way to make a draft and keep the plan.
- **Delete a planned post in one step.** Today it has to go back to review
  first (`DELETABLE` in `review/ReviewPostScreen.kt`).
- **Update the GitHub Actions.** Several run on the deprecated Node.js 20, and
  setup-java v4 gets no more updates. `release.yml` pins them by commit.

## Ideas

- **Video**, e.g. a shared screen recording. See SPEC.md, *Open questions*.
- **More feeds in Sources**: Mastodon hashtags, 9GAG, PieFed communities
  (PieFed does not answer Lemmy's API), and videos from Lemmy.
- **More platforms**, such as Pixelfed. Channels already detect the platform,
  but only Mastodon can be connected.

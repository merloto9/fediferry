# Open points

Missing features, improvements and ideas. A finished one is removed here and
noted in [CHANGELOG.md](../CHANGELOG.md) under *Unreleased*. Bugs go in
[bugs.md](bugs.md).

## Next

- **Confirm that a post went out.** Without a server, `PhonePublishWorker`
  only notifies when sending finally failed. Show "Posted" with a link to the
  post, or "Scheduled for …".
- **Warn about hashtags that will not be posted.** When hashtags are picked
  but the text has no `{tags}`, the editor says nothing.
- **Copy a planned post to a draft.** Taking back a post Mastodon holds always
  cancels it there; there is no way to make a draft and keep the plan.
- **Delete a planned post in one step.** Today it has to go back to review
  first (`DELETABLE` in `review/ReviewPostScreen.kt`).
- **One release workflow for app and server.** Today a tag starts two that do
  not wait for each other. Check the tag and changelog, build and test both,
  publish only when both pass. Test the signed APK as an update over the last
  release, fail if the server upgrade cannot be tested, and make the manual
  start a dry run.

## Ideas

- **Video**, e.g. a shared screen recording. See SPEC.md, *Open questions*.
- **More platforms**, such as Pixelfed. Channels already detect the platform,
  but only Mastodon can be connected.

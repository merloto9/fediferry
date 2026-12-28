# Bugs

Known bugs that are not fixed yet. A fixed one is removed here and noted in
[CHANGELOG.md](../CHANGELOG.md) under *Unreleased*. Missing features and ideas
go in [open-points.md](open-points.md).

## App

### Mastodon's queue fails silently

Without a server, `PhoneBackend.mastodonQueue()` swallows every error and
returns an empty list. Publishing then shows an empty queue while Mastodon
still holds posts, and slot planning ignores them.

Expected: say that the queue could not be read, and offer to sign in again on
401/403 or a missing scope.

### "Clean older links" finds nothing

`ItemRepository` looks for candidates in the old `items` table
(`items.observeInbox()`), but posts now live in the phone project's tables.
The check in Settings therefore always comes back empty.

Expected: check the phone project's posts, or remove the feature.

## Release

### A manually started release publishes no server image

`release.yml` started by hand creates the tag with `GITHUB_TOKEN`, and GitHub
starts no other workflow for such a tag, so `server-image.yml` does not run.
README.md (*Releasing*) says it does the same as pushing a tag.

Until fixed: release by pushing the tag.

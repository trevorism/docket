# docket
![Build](https://github.com/trevorism/docket/actions/workflows/deploy.yml/badge.svg)
![GitHub last commit](https://img.shields.io/github/last-commit/trevorism/docket)
![GitHub language count](https://img.shields.io/github/languages/count/trevorism/docket)
![GitHub top language](https://img.shields.io/github/languages/top/trevorism/docket)

The registry of work items that carry Cardano bounties. It reads public issue trackers so that
[attest](https://github.com/trevorism/attest) can tell when an item was resolved, by which contribution,
and who claimed the payout. The design is in attest's `WORK_BOUNTIES.md`.

docket only reads. It never comments, labels or writes to a tracker.

## API

| Route | Access | What it answers |
|---|---|---|
| `GET /api/item?ref=github:owner/repo%2342` | open | The item as its tracker shows it, whether it takes bounties, and its id once registered |
| `POST /api/item` `{"ref": "..."}` | token | Registers an open item that takes bounties. Its feed is `work:<id>` |
| `GET /api/item/{id}` | open | A registered item as its tracker shows it now |
| `GET /api/item/{id}/resolution` | open | Whether it resolved, when, by which contribution, and the payout claims on it |
| `POST /api/webhook/github` | open | An optional GitHub webhook that asks attest to look again |

In a URL, `#` starts a fragment and is never sent, so write it as `%23`, or pass the issue's own URL:
`/api/item?ref=https://github.com/owner/repo/issues/42`.

An item's id is the first 63 bits of the SHA-256 of its canonical reference, so a feed name commits to
exactly one work item and a registry entry whose reference does not hash to its id is ignored.

An item counts as resolved only when a merged pull request closed it. A squash merge counts too: GitHub
records the merge's commit as the closer, so docket follows that commit back to the one merged pull request
in the same repository that introduced it. It does not count if it was closed by hand, or by a commit that
reached the branch without exactly one merged pull request. `resolvedAt` is the moment it closed.

A payout claim is a line such as `payout: addr1...` in the contribution's description or in a comment on it.
docket hands attest every one that mentions a payout address, with its author's immutable account id and
whether anyone but that author has changed it. GitHub's edit history shows who made each edit, so the author
may correct their own claim, but an edit by anyone else, or a revision deleted from the history, voids it. A
description counts from when the pull request was opened, so any comment outranks it. attest decides which
claim is valid.

## For maintainers

Anyone can fund an issue in a public repository. To refuse bounties:

- for the whole project, commit `.github/trevorism-bounties.yml` containing `bounties: closed`
- for one issue, label it `no-bounty`

Opting out stops new bounties. Bounties already locked still settle.

To have payouts settle without waiting for the hourly check, add a webhook that points at
`https://docket.project.trevorism.com/api/webhook/github`, uses content type `application/json`, and sends
issues, pull requests and issue comments. It needs no secret: a delivery is only a hint to look again.

## Running it

docket reads GitHub through a read-only token held in Secret Manager at
`projects/trevorism-keys/secrets/docket-github-token`. Outside Google Cloud, set `DOCKET_GITHUB_TOKEN` instead.

# How to build
`gradle clean build`

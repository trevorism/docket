Feature: the docket answers what it can without reading any tracker

  These scenarios need neither docket's GitHub token nor any tracker to be up, so they hold for every
  deployment: references are checked before anything is looked up, registering stays behind a token,
  the registry is reachable with docket's own credentials, and GitHub webhooks are accepted.

  Scenario: a malformed reference is refused with the forms that work
    When someone describes the work item "trevorism/attest#42"
    Then the docket refuses it as a bad request that suggests "github:owner/repo#42"

  Scenario: registering an item takes a token
    When someone registers "github:trevorism/attest#42" without a token
    Then the docket refuses to register it

  Scenario: an id nothing was registered under has no resolution
    When someone asks for the resolution of item "1"
    Then the docket says there is no such item

  Scenario: GitHub's ping is answered
    When GitHub pings the webhook
    Then the docket answers "pong"

  Scenario: a closed issue on a tracker with nothing on the docket nudges nobody
    When GitHub reports an issue closed on a repository with nothing on the docket
    Then the docket acknowledges it without nudging attest

package com.trevorism.model

import groovy.transform.EqualsAndHashCode
import groovy.transform.TypeChecked

import java.util.regex.Matcher
import java.util.regex.Pattern

@TypeChecked
@EqualsAndHashCode
class ItemReference {

    static final String GITHUB = "github"
    static final String JIRA = "jira"

    private static final Pattern GITHUB_SHORT_FORM =
            ~/(?i)^github:([a-z0-9][a-z0-9-]{0,38})\/([a-z0-9._-]{1,100})#([1-9][0-9]{0,8})$/
    private static final Pattern GITHUB_ISSUE_URL =
            ~/(?i)^https:\/\/github\.com\/([a-z0-9][a-z0-9-]{0,38})\/([a-z0-9._-]{1,100})\/issues\/([1-9][0-9]{0,8})\/?$/
    private static final Pattern JIRA_SHORT_FORM =
            ~/(?i)^jira:([a-z0-9][a-z0-9.-]{0,252}\.[a-z]{2,})\/([a-z][a-z0-9_]+)-([1-9][0-9]{0,8})$/

    final String provider
    final String owner
    final String name
    final String key

    private ItemReference(String provider, String owner, String name, String key) {
        this.provider = provider
        this.owner = owner
        this.name = name
        this.key = key
    }

    static ItemReference parse(String raw) {
        String text = raw?.trim()
        if (!text) {
            throw new IllegalArgumentException("A work item reference is required, such as github:owner/repo#42")
        }
        Matcher shortForm = GITHUB_SHORT_FORM.matcher(text)
        if (shortForm.matches()) {
            return onGitHub(shortForm.group(1), shortForm.group(2), shortForm.group(3))
        }
        Matcher issueUrl = GITHUB_ISSUE_URL.matcher(text)
        if (issueUrl.matches()) {
            return onGitHub(issueUrl.group(1), issueUrl.group(2), issueUrl.group(3))
        }
        Matcher jiraForm = JIRA_SHORT_FORM.matcher(text)
        if (jiraForm.matches()) {
            String project = jiraForm.group(2).toUpperCase()
            return new ItemReference(JIRA, jiraForm.group(1).toLowerCase(), project,
                    "${project}-${jiraForm.group(3)}".toString())
        }
        throw new IllegalArgumentException("'${text}' is not a work item reference; use github:owner/repo#42, " +
                "a GitHub issue URL, or jira:site/KEY-123")
    }

    private static ItemReference onGitHub(String owner, String repository, String number) {
        if (repository == "." || repository == "..") {
            throw new IllegalArgumentException("'${repository}' is not a repository name")
        }
        return new ItemReference(GITHUB, owner.toLowerCase(), repository.toLowerCase(), number)
    }

    String getTracker() {
        return "${provider}:${owner}/${name}".toString()
    }

    String getCanonical() {
        return provider == JIRA ? "${JIRA}:${owner}/${key}".toString() : "${tracker}#${key}".toString()
    }

    @Override
    String toString() {
        return canonical
    }
}

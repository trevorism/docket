package com.trevorism.model

import groovy.transform.EqualsAndHashCode
import groovy.transform.TypeChecked

import java.util.regex.Matcher
import java.util.regex.Pattern

@TypeChecked
@EqualsAndHashCode
class ContributionReference {

    private static final Pattern GITHUB_PULL =
            ~/(?i)^github:([a-z0-9](?:[a-z0-9-]{0,38}))\/([a-z0-9._-]{1,100})\/pull\/([1-9][0-9]{0,8})$/

    final String provider
    final String owner
    final String name
    final int number

    ContributionReference(String provider, String owner, String name, int number) {
        this.provider = provider
        this.owner = owner.toLowerCase()
        this.name = name.toLowerCase()
        this.number = number
    }

    static ContributionReference githubPull(String nameWithOwner, int number) {
        List<String> parts = nameWithOwner.split("/").toList()
        if (parts.size() != 2) {
            throw new IllegalStateException("GitHub named a repository that is not owner/name: ${nameWithOwner}")
        }
        return new ContributionReference(ItemReference.GITHUB, parts[0], parts[1], number)
    }

    static ContributionReference parse(String raw) {
        Matcher pull = GITHUB_PULL.matcher(raw?.trim() ?: "")
        if (!pull.matches()) {
            throw new IllegalArgumentException("'${raw}' is not a contribution reference; use github:owner/repo/pull/57")
        }
        return new ContributionReference(ItemReference.GITHUB, pull.group(1), pull.group(2),
                Integer.parseInt(pull.group(3)))
    }

    String getCanonical() {
        return "${provider}:${owner}/${name}/pull/${number}".toString()
    }

    @Override
    String toString() {
        return canonical
    }
}

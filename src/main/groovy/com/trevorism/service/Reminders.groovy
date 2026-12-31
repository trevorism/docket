package com.trevorism.service

import com.trevorism.model.Contribution
import com.trevorism.model.ContributionReference
import com.trevorism.model.DocketItem
import com.trevorism.model.ItemDescription
import com.trevorism.model.ItemReference
import com.trevorism.model.LockedBounty
import com.trevorism.model.Reminder
import com.trevorism.model.Resolution
import com.trevorism.tracker.GitHubBot
import groovy.transform.TypeChecked
import jakarta.inject.Singleton
import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.util.concurrent.ConcurrentHashMap

@Singleton
@TypeChecked
class Reminders {

    private static final Logger log = LoggerFactory.getLogger(Reminders)

    private final ItemRegistry registry
    private final Docket docket
    private final EscrowBoard board
    private final GitHubBot bot
    private final Set<String> posting = ConcurrentHashMap.newKeySet()

    Reminders(ItemRegistry registry, Docket docket, EscrowBoard board, GitHubBot bot) {
        this.registry = registry
        this.docket = docket
        this.board = board
        this.bot = bot
    }

    Reminder remind(String id, String network) {
        EscrowBoard.checkedNetwork(network)
        DocketItem registered = registry.get(id)
        if (!registered) {
            return null
        }
        Resolution resolution = docket.resolutionOf(registered)
        Contribution contribution = resolution.contribution
        if (!resolution.resolved) {
            return Reminder.skipped(id, contribution?.ref, "${resolution.ref} has not resolved: ${resolution.unresolvedBecause}".toString())
        }
        if (!contribution.author) {
            return Reminder.skipped(id, contribution.ref, "no person authored ${contribution.ref}, so nobody can claim its bounty".toString())
        }
        if (registered.remindedContribution == contribution.ref) {
            return Reminder.skipped(id, contribution.ref, "its author was already reminded")
        }
        ItemDescription description = docket.describeItem(registered)
        if (description.optedOut) {
            return Reminder.skipped(id, contribution.ref, "${resolution.ref} does not take bounties: ${description.optedOutBecause}".toString())
        }
        if (!posting.add(id)) {
            return Reminder.skipped(id, contribution.ref, "a reminder about this item is already being posted")
        }
        try {
            return post(registered, resolution, network)
        } finally {
            posting.remove(id)
        }
    }

    protected long now() {
        return System.currentTimeMillis()
    }

    private Reminder post(DocketItem registered, Resolution resolution, String network) {
        String contribution = resolution.contribution.ref
        GitHubBot.Conversation conversation = bot.conversation(ContributionReference.parse(contribution))
        if (conversation.earlierComment) {
            record(registered, contribution)
            return new Reminder(itemId: registered.id, contribution: contribution, commentUrl: conversation.earlierComment,
                    skippedBecause: "its author was already reminded")
        }
        if (conversation.locked) {
            return Reminder.skipped(registered.id, contribution, "the conversation on ${contribution} is locked".toString())
        }
        long now = now()
        List<LockedBounty> payable = board.lockedOn(registered.id, network)
                .findAll { LockedBounty bounty -> bounty.canPayFor(resolution.resolvedAt, now) }
        if (!payable) {
            return Reminder.skipped(registered.id, contribution, "no bounty on ${network} can still pay for ${resolution.ref}".toString())
        }
        String body = ReminderComment.compose(ItemReference.parse(resolution.ref), network, payable, board.url)
        String url = bot.comment(conversation, body)
        record(registered, contribution)
        return new Reminder(itemId: registered.id, contribution: contribution, posted: true, commentUrl: url)
    }

    private void record(DocketItem registered, String contribution) {
        try {
            registry.remindedAbout(registered, contribution)
        } catch (Exception e) {
            log.warn("Reminded the author of {} but could not record it on item {}: {}", contribution, registered.id, e.message)
        }
    }
}

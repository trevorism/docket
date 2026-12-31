package com.trevorism.service

import com.trevorism.model.ItemReference
import com.trevorism.model.LockedBounty
import groovy.transform.TypeChecked

import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

@TypeChecked
class ReminderComment {

    static final String GUIDE = "https://github.com/trevorism/attest/blob/master/WORK_BOUNTIES.md"
    static final String MAINNET = "mainnet"

    private static final DateTimeFormatter DEADLINE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC)

    static String compose(ItemReference item, String network, List<LockedBounty> bounties, String escrowUrl) {
        List<LockedBounty> byDeadline = bounties.sort(false) { LockedBounty bounty -> bounty.deadline }
        List<String> lines = [
                "This pull request resolved ${item.owner}/${item.name}#${item.key}, which has ${amount(byDeadline)} locked for it on Cardano ${network}. It is paid to this pull request's author.".toString(),
                "",
                "To collect it, the author posts a comment here with this line on its own:",
                "",
                "```",
                "payout: <your Cardano address>",
                "```",
                "",
                "A ${network} address starts with `${addressPrefix(network)}`.".toString(),
                "",
                "The line counts only if it comes from this pull request's author, names exactly one address, and nobody else has edited it. If you posted one and have not been paid, a fresh comment is the quickest fix.",
                "",
                "| Bounty | Locked | Claimable until |",
                "|---|---|---|"
        ]
        lines.addAll(byDeadline.collect { LockedBounty bounty -> row(bounty, escrowUrl) })
        lines.addAll([
                "",
                "After its date, a bounty's funder can take it back. attest pays within the hour of a valid line, or at once from Check now on the bounty's page.",
                "",
                "<sub>This account posts one comment on a pull request, and only when a bounty waits on it. [How these bounties work](${GUIDE}). A repository refuses bounties by committing `.github/trevorism-bounties.yml` containing `bounties: closed`.</sub>".toString()
        ])
        return lines.join("\n")
    }

    static String addressPrefix(String network) {
        return network == MAINNET ? "addr1" : "addr_test1"
    }

    static String ada(BigInteger lovelace) {
        return new BigDecimal(lovelace).movePointLeft(6).setScale(6, RoundingMode.UNNECESSARY).stripTrailingZeros().toPlainString()
    }

    private static String amount(List<LockedBounty> bounties) {
        BigInteger total = bounties.inject(BigInteger.ZERO) { BigInteger sum, LockedBounty bounty -> sum + bounty.lovelace } as BigInteger
        return bounties.size() == 1 ? "a bounty of ${ada(total)} ADA".toString() :
                "${bounties.size()} bounties totalling ${ada(total)} ADA".toString()
    }

    private static String row(LockedBounty bounty, String escrowUrl) {
        return "| [${bounty.txHash.take(8)}#${bounty.outputIndex}](${escrowUrl}/#/bounty/${bounty.txHash}/${bounty.outputIndex}) | ${ada(bounty.lovelace)} ADA | ${DEADLINE.format(Instant.ofEpochMilli(bounty.deadline))} |".toString()
    }
}

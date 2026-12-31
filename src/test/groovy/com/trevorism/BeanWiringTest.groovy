package com.trevorism

import com.trevorism.controller.ItemController
import com.trevorism.controller.ReminderController
import com.trevorism.controller.WebhookController
import com.trevorism.micronaut.TrevorismSecurityRule
import com.trevorism.service.Docket
import com.trevorism.tracker.ContributionAdapter
import com.trevorism.tracker.GitHubAdapter
import com.trevorism.tracker.TrackerAdapter
import io.micronaut.context.ApplicationContext
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertTrue

class BeanWiringTest {

    @Test
    void theControllersAndEverythingUnderThemResolve() {
        withContext { ApplicationContext context ->
            assertTrue(context.getBean(ItemController) != null)
            assertTrue(context.getBean(WebhookController) != null)
            assertTrue(context.getBean(ReminderController) != null)
            assertTrue(context.getBean(Docket) != null)
        }
    }

    @Test
    void gitHubServesAsBothTrackerAndContributionHost() {
        withContext { ApplicationContext context ->
            assertEquals([GitHubAdapter], context.getBeansOfType(TrackerAdapter)*.class)
            assertEquals([GitHubAdapter], context.getBeansOfType(ContributionAdapter)*.class)
        }
    }

    @Test
    void theSecurityRuleIsPresentSoThatSecureIsNotADecoration() {
        withContext { ApplicationContext context ->
            assertTrue(context.findBean(TrevorismSecurityRule).present,
                    "without this bean every annotated route would still be public")
        }
    }

    private static void withContext(Closure work) {
        ApplicationContext context = ApplicationContext.run()
        try {
            work.call(context)
        } finally {
            context.close()
        }
    }
}

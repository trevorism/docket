package com.trevorism.factory

import com.trevorism.data.FastDatastoreRepository
import com.trevorism.data.Repository
import com.trevorism.event.DefaultEventClient
import com.trevorism.event.EventClient
import com.trevorism.https.AppClientSecureHttpClient
import com.trevorism.https.SecureHttpClient
import com.trevorism.model.DocketItem
import com.trevorism.model.WorkResolvedEvent
import io.micronaut.context.annotation.Factory
import jakarta.inject.Singleton

@Factory
class BeanFactory {

    @Singleton
    SecureHttpClient secureHttpClient() {
        return new AppClientSecureHttpClient()
    }

    @Singleton
    Repository<DocketItem> docketItemRepository(SecureHttpClient secureHttpClient) {
        return new FastDatastoreRepository<>(DocketItem, secureHttpClient)
    }

    @Singleton
    EventClient<WorkResolvedEvent> workResolvedEvents(SecureHttpClient secureHttpClient) {
        return new DefaultEventClient<>(secureHttpClient)
    }
}

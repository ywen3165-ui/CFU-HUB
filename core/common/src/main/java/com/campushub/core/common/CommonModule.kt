package com.campushub.core.common

import org.koin.dsl.module

val commonModule = module {
    single<AppDispatchers> { DefaultAppDispatchers() }
}

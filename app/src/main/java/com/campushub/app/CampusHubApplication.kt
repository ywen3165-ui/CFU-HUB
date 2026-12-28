package com.campushub.app

import android.app.Application
import com.campushub.core.common.commonModule
import com.campushub.core.data.dataModule
import com.campushub.service.chaoxing.chaoxingModule
import com.campushub.service.contract.ServiceRegistry
import com.campushub.service.daomeng.daomengModule
import com.campushub.service.pangguai.pangguaiModule
import com.campushub.service.quzhi.quzhiModule
import com.campushub.service.shandong.shandongModule
import com.campushub.service.tmall.tmallModule
import com.campushub.service.wanxiao.wanxiaoModule
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

class CampusHubApplication : Application() {

    val registry: ServiceRegistry
        get() = GlobalContext.get().get()

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@CampusHubApplication)
            modules(
                commonModule,
                dataModule,
                appModule,
                chaoxingModule,
                tmallModule,
                wanxiaoModule,
                daomengModule,
                pangguaiModule,
                quzhiModule,
                shandongModule,
            )
        }
    }
}

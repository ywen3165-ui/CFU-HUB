package com.campushub.app

import com.campushub.service.chaoxing.ChaoxingService
import com.campushub.service.contract.CampusService
import com.campushub.service.contract.DefaultServiceRegistry
import com.campushub.service.contract.ServiceRegistry
import com.campushub.service.daomeng.DaomengService
import com.campushub.service.pangguai.PangguaiService
import com.campushub.service.quzhi.QuzhiService
import com.campushub.service.shandong.ShandongService
import com.campushub.service.tmall.TmallService
import com.campushub.service.wanxiao.WanxiaoService
import org.koin.dsl.module

val appModule = module {
    single<ServiceRegistry> {
        DefaultServiceRegistry(
            listOf<CampusService>(
                get<ChaoxingService>(),
                get<QuzhiService>(),
                get<TmallService>(),
                get<PangguaiService>(),
                get<DaomengService>(),
                get<ShandongService>(),
                get<WanxiaoService>(),
            ),
        )
    }
}

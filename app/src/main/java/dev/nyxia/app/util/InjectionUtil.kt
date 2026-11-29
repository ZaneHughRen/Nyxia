package dev.nyxia.app.util

import dev.nyxia.app.data.AppsRepository

import dev.nyxia.app.view.apps.AppsFactory
import dev.nyxia.app.view.list.ListFactory



object InjectionUtil {

    private val appsRepository = AppsRepository()


    fun getAppsFactory() : AppsFactory {
        return AppsFactory(appsRepository)
    }

    fun getListFactory(): ListFactory {
        return ListFactory(appsRepository)
    }
}

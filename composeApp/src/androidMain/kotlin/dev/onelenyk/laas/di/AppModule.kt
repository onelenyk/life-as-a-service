package dev.onelenyk.laas.di

import dev.onelenyk.laas.permissions.DefaultPermissionData
import dev.onelenyk.laas.permissions.DefaultPermissionRequester
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionRequester
import org.koin.dsl.module

val appModule = module {
    single<PermissionData> { DefaultPermissionData() }
    single<PermissionRequester> { DefaultPermissionRequester(get(), get()) }
}

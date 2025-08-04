package dev.onelenyk.laas.navigation

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.value.Value
import dev.onelenyk.laas.permissions.PermissionData
import dev.onelenyk.laas.permissions.PermissionRequester
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class RootComponent(
    componentContext: ComponentContext,
    private val activity: androidx.activity.ComponentActivity,
) : ComponentContext by componentContext, KoinComponent {

    private val permissionData: PermissionData by inject()
    private val permissionRequester: PermissionRequester by inject()

    private val navigation = StackNavigation<Configuration>()

    val childStack: Value<ChildStack<*, Child>> =
        childStack(
            source = navigation,
            serializer = Configuration.serializer(),
            initialConfiguration = Configuration.Main,
            handleBackButton = true,
            childFactory = ::createChild
        )

    private fun createChild(config: Configuration, context: ComponentContext): Child =
        when (config) {
            is Configuration.Main -> Child.Main(mainComponent(context))
        }

    private fun mainComponent(componentContext: ComponentContext): MainComponent =
        DefaultMainComponent(
            componentContext = componentContext,
            permissionData = permissionData,
            permissionRequester = permissionRequester,
            activity = activity,
        )

    sealed class Child {
        data class Main(val component: MainComponent) : Child()
    }

    @Serializable
    sealed class Configuration {
        @Serializable
        data object Main : Configuration()
    }
}

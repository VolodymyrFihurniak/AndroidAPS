package app.aaps.plugins.nativecgm.di

import app.aaps.core.interfaces.di.FeatureMemberInjectors
import app.aaps.plugins.nativecgm.SensorLinkService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ClassKey
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.IntoMap
import dev.zacsweers.metro.MembersInjector
import dev.zacsweers.metro.Provides

/** Android makes a service itself, so [app.aaps.core.objects.workflow.MetroService] fills its fields from this map. */
@ContributesTo(AppScope::class)
@BindingContainer
object NativeCgmMemberInjectors {

    @Provides
    @FeatureMemberInjectors
    @IntoMap
    @ClassKey(SensorLinkService::class)
    fun bindSensorLinkService(injector: MembersInjector<SensorLinkService>): MembersInjector<*> = injector
}

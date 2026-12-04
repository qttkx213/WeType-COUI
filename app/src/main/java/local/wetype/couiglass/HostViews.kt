package local.wetype.couiglass

import android.view.View

internal val View.hostId: Int get() = HostResources.hostId(this)
internal inline fun <reified T : View> View.findHostViewById(id: Int): T? = findHostView(this, id) as? T

@PublishedApi
internal fun findHostView(root: View, id: Int): View? = HostResources.find(root, id)

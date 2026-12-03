package fr.husi.bg

internal class FakeDesktopNotificationSender : DesktopNotificationSender {

    sealed interface Event {
        data class Show(
            val id: Int,
            val title: String,
            val message: String,
            val options: DesktopNotificationOptions,
        ) : Event

        data class Dismiss(val id: Int) : Event
    }

    private var nextId = 1
    val events = mutableListOf<Event>()
    val shown = mutableListOf<Event.Show>()
    val dismissedIds = mutableListOf<Int>()
    val activeIds = linkedSetOf<Int>()

    override fun show(
        title: String,
        message: String,
        options: DesktopNotificationOptions,
        onActivated: () -> Unit,
    ): DesktopNotificationHandle {
        val id = nextId++
        val event = Event.Show(id, title, message, options)
        events += event
        shown += event
        activeIds += id
        return DesktopNotificationHandle {
            activeIds.remove(id)
            dismissedIds += id
            events += Event.Dismiss(id)
        }
    }
}

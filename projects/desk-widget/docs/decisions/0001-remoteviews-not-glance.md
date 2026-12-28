# The widgets are plain RemoteViews, not Jetpack Glance

A box must open beside the tapped place. A tap on RemoteViews starts the activity with the tapped view's bounds (`Intent.sourceBounds`), also for a row of a list. The launcher adds those bounds to the intent, which only a mutable `PendingIntent` lets it do; the intent names its activity.

Glance sends list taps through an activity of its own, which loses them. The rows also need exact heights to fit eight accounts in 302 dp. The price: XML layouts, and more code for the list. The boxes are ordinary Compose.

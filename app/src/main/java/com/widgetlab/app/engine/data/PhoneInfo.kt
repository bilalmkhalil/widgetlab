package com.widgetlab.app.engine.data

import android.content.Context
import com.widgetlab.app.engine.tr
import kotlinx.serialization.Serializable

/** One cell of the Phone widget: what it is, the figure, and the figure's unit. */
@Serializable
data class PhoneFact(val name: String, val value: String, val unit: String = "")

@Serializable
data class PhoneData(
    /** Without the maker in front (Reno15 5G). */
    val name: String,
    /** Under the name: the chip, or the system at the sizes that have no cell for it. */
    val chip: String,
    val os: String,
    val ram: PhoneFact,
    val storage: PhoneFact,
    val screen: PhoneFact,
    /** The maker's system by its number (ColorOS, 17). */
    val system: PhoneFact,
    /** Names the picture of this phone in [PhonePicture]; empty until there is one. */
    val photo: String = "",
)

/** The Phone widget. Everything in it but the picture is what [DeviceProvider] has read. */
object PhoneProvider : DataProvider {
    const val KEY = "phone.data"
    override val keys = mapOf(KEY to "The phone: its name, chip, memory, storage, screen and system")

    override fun collect(context: Context, out: MutableMap<String, String>) {
        out[KEY] = of(out, PhonePicture.stamp(context))
    }

    /** From the values of [DeviceProvider], or samples of them. */
    fun of(v: Map<String, String>, photo: String): String {
        fun at(key: String) = v[key].orEmpty()
        /** "512 GB" is the figure 512 and the unit GB. */
        fun fact(name: String, text: String) = text.replace('\u00A0', ' ').let { PhoneFact(name, it.substringBeforeLast(' '), it.substringAfterLast(' ', "")) }
        val os = at("device.os")
        val number = os.substringAfterLast(' ')
        return BoardJson.encodeToString(
            PhoneData.serializer(),
            PhoneData(
                // A OnePlus 12 is not called 12.
                name = at("device.short_name").let { if (it.firstOrNull()?.isDigit() == true) at("device.name") else it }, chip = at("device.chip"), os = os,
                ram = fact(tr("RAM"), at("ram.total")),
                storage = fact(tr("Storage"), at("storage.total")),
                screen = fact(tr("Screen"), at("device.refresh")),
                system = PhoneFact(os.substringBeforeLast(' '), number.removeSuffix(".0")),
                photo = photo,
            ),
        )
    }
}

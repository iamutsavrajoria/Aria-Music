package com.music.innertube.models.body

import com.music.innertube.models.Context
import kotlinx.serialization.Serializable

@Serializable
data class BrowseBody(
  val context: Context,
  val browseId: String?,
  val params: String?,
  val continuation: String?,
  /** Picks the country of the charts page ("ZZ" is global). Left out of the request when null. */
  val formData: FormData? = null,
) {
  @Serializable data class FormData(val selectedValues: List<String>)
}

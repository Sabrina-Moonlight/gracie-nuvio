package com.gracie.app.features.settings

import androidx.compose.foundation.lazy.LazyListScope
import com.gracie.app.features.addons.AddonListRow
import com.gracie.app.features.addons.addonsPageContent

internal fun LazyListScope.addonsSettingsContent(rows: List<AddonListRow>) {
    addonsPageContent(rows)
}

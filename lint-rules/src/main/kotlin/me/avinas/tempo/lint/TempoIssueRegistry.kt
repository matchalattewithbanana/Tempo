package me.avinas.tempo.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API
import com.android.tools.lint.detector.api.Issue

class TempoIssueRegistry : IssueRegistry() {
    override val api: Int = CURRENT_API
    override val minApi: Int = CURRENT_API
    override val issues: List<Issue> = listOf(
        TempoUiLabelDetector.BLANK_DESCRIPTION,
        TempoUiLabelDetector.HARDCODED_LABEL,
        TempoClickRoleDetector.MISSING_ROLE,
        TempoIconSizeDetector.SMALL_ICON_BUTTON
    )
    override val vendor: Vendor = Vendor(
        vendorName = "Tempo",
        identifier = "me.avinas.tempo.lint",
        feedbackUrl = "https://github.com/matchalattewithbanana/Tempo/issues"
    )
}

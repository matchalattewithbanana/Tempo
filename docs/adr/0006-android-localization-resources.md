# 0006. Store UI copy in Android resources

## Context

Text embedded in Compose can prevent translation and make number, plural and
word-order changes difficult. Imported artist and track metadata belongs to
the listener's library and should be displayed as supplied.

## Decision

Move UI copy to `app/src/main/res/values/strings.xml`. Use indexed arguments
where translated text may reorder values. Use a plural resource when the words
change with the quantity. Keep library metadata as arguments to those resources
when a label places user data into a sentence. Use the default resources for
keys that translators have yet to provide.

Keep the [four exact illustration paths](../design/adoption-metrics.md) in the
art inventory. The separate direct text-site report distinguishes literals and
templates and exposes paths outside that inventory. Changes to the exemptions
require their own evidence. See [the text inventory change](https://github.com/matchalattewithbanana/Tempo/pull/266).

## Consequences

Check the missing-key TSV in the CI quality artifact when changing copy.
The report counts keys per locale and does not score wording or individual
plural forms. Leave gaps visible for human translation. Review mixed text
expressions and resource usage manually because the scanner only inventories
direct arguments.

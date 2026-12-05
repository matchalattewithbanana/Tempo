#!/usr/bin/env Rscript
# Summarize paired host benchmark repetitions without treating them as
# independent devices. Input: period_benchmark.py JSONL, output: CSV.
# Dependency: install.packages("jsonlite")
if (!requireNamespace("jsonlite", quietly = TRUE)) {
  stop("Install jsonlite with install.packages('jsonlite')")
}
args <- commandArgs(trailingOnly = TRUE)
if (length(args) != 2L) {
  stop("Usage: Rscript tools/performance/report_period.R input.jsonl output.csv")
}
records <- lapply(readLines(args[1], warn = FALSE), jsonlite::fromJSON)
fixtures <- Filter(function(x) !is.null(x$events), records)
if (!length(fixtures)) stop("No benchmark fixtures")
summarize_fixture <- function(x) {
  old <- x$old_samples_ms
  new <- x$new_samples_ms
  valid <- is.numeric(old) && is.numeric(new) &&
    length(old) == x$repeats && length(new) == x$repeats &&
    length(old) > 0L && all(is.finite(c(old, new))) &&
    all(old > 0) && all(new >= 0)
  if (!valid) stop("Missing or invalid paired samples; rerun benchmark")
  delta <- old - new
  data.frame(
    events = x$events,
    parity_checks = x$parity_checks,
    repetitions = x$repeats,
    old_median_ms = median(old),
    new_median_ms = median(new),
    median_reduction_pct = 100 * (1 - median(new) / median(old)),
    paired_median_delta_ms = median(delta),
    paired_delta_iqr_ms = IQR(delta),
    improved_repetitions = sum(delta > 0)
  )
}
report <- do.call(rbind, lapply(fixtures, summarize_fixture))
report <- report[order(report$events), ]
if (anyDuplicated(report$events)) stop("Duplicate fixture sizes")
write.csv(report, args[2], row.names = FALSE)
print(report, row.names = FALSE)
cat("\nDescriptive host measurements only; no device-level inference.\n")

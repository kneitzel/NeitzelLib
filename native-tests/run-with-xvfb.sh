#!/bin/sh

# Preserve the caller's stderr across Ubuntu's xvfb-run, which merges the
# wrapped command's stderr into stdout. Debian's wrapper uses descriptor 3
# for its own logs, so pass the original stderr on descriptor 9.
exec xvfb-run -a sh -c 'exec "$@" 2>&9 9>&-' sh "$@" 9>&2

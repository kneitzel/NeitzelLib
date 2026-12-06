#!/bin/sh

# Preserve the caller's stderr across Ubuntu's xvfb-run, which merges the
# wrapped command's stderr into stdout.
exec xvfb-run -a sh -c 'exec "$@" 2>&3 3>&-' sh "$@" 3>&2

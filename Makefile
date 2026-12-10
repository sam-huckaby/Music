.DEFAULT_GOAL := help

MAJOR ?= 0
DRY_RUN ?= 0

.PHONY: help publish

help:
	@printf '%s\n' 'make publish                 Publish the next Android minor version' \
		'make publish MAJOR=1         Publish the next Android major version' \
		'make publish DRY_RUN=1       Preview without building or uploading' \
		'./publish --major --dry-run  Equivalent flag-based preview'

publish:
	@case "$(MAJOR):$(DRY_RUN)" in 0:0|0:1|1:0|1:1) ;; *) \
		printf '%s\n' 'MAJOR and DRY_RUN must be 0 or 1.' >&2; exit 2 ;; esac
	@./publish $(if $(filter 1,$(MAJOR)),--major) $(if $(filter 1,$(DRY_RUN)),--dry-run)

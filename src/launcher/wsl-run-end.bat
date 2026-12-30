@rem java ended by itself: nothing left for the WSL watcher to end. break> keeps ERRORLEVEL.
if defined SKATE_RUN_STATE break>"%SKATE_RUN_STATE%"

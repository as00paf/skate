@rem A run started from WSL (TLG-199, wsl-delegate.sh): its id goes to java. What java starts itself must not inherit it.
set SKATE_RUN_ID=%SKATE_WSL_RUN%
set SKATE_RUN_STATE=%SKATE_WSL_STATE%
set SKATE_WSL_RUN=
set SKATE_WSL_STATE=
if defined SKATE_RUN_ID set DEFAULT_JVM_OPTS=%DEFAULT_JVM_OPTS% -Dskate.wsl.run=%SKATE_RUN_ID%

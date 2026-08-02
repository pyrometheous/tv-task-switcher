package com.recents.switcher.system;

// Minimal AIDL bridge used to run a single shell command with the
// shell/root privilege Shizuku grants to its UserService process - see
// ShellUserService.kt and ShizukuShell.kt.
interface IShellService {
    // Returns "<exitCode>\n<stdout+stderr>".
    String exec(String command) = 1;

    // Shizuku calls this exact transaction code directly to ask the
    // service process to clean up and exit - see the Shizuku-API docs
    // ("UserService" section) for why the code must be hardcoded like this.
    void destroy() = 16777114;
}

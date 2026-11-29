package io.github.sadami3066.sora.shell

fun shouldAutoInstallLinux(supported: Boolean, state: LinuxInstallState): Boolean =
    supported && state is LinuxInstallState.NotInstalled

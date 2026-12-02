/*
 * Loading the port's native library.
 *
 * Kept away from the activity so the failure path is testable on the JVM: the host only has to
 * draw [PortBoot]. A missing library, a library built for another ABI and a core that is not
 * installed all end as a [PortBoot.Failed] with the facts a player needs — never an exception out
 * of `onCreate`.
 */

package dev.stonedmodder.colosseum.core.launch

import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.install.CoreInstallMessages
import dev.stonedmodder.colosseum.core.install.ElfAbi
import dev.stonedmodder.colosseum.core.install.ElfInspection
import java.io.File

/** What the game surface should draw. */
sealed interface PortBoot {
    /** `System.loadLibrary` returned: the port owns the surface. */
    data object Running : PortBoot

    /** The port could not start. [title] and [detail] are shown verbatim. */
    data class Failed(val title: String, val detail: String) : PortBoot
}

object NativePortLoader {

    /**
     * Loads [core]'s library through `System.loadLibrary`, after reading the library's own ELF
     * header.
     *
     * A filename is not evidence: `libsms_port.so` can be an x86_64 object, or not an ELF at all.
     * The header is checked here, immediately before the load, so a library the launcher did not
     * verify (installed by hand, restored from a backup, replaced after install) is refused with a
     * sentence instead of becoming an `UnsatisfiedLinkError` deep inside the port.
     *
     * @param inspect injected so a test can prove the branch without a device.
     * @param load injected so a unit test can prove both branches without a device.
     */
    fun load(
        core: NativeCore,
        deviceAbi: String,
        expectedLibraryPath: String,
        libraryName: String = FileSystemNativeCore.LIBRARY_NAME,
        inspect: (File) -> ElfInspection = { ElfAbi.inspect(it) },
        load: (String) -> Unit = { System.loadLibrary(it) }
    ): PortBoot {
        if (core !is NativeCore.Installed) {
            return PortBoot.Failed(
                title = "The native port is not installed",
                detail = buildString {
                    append(NativeCoreMessages.missing(core) ?: NativeCoreMessages.NOT_PROBED)
                    append("\n\n")
                    append("Device ABI: $deviceAbi\n")
                    append("Expected library: $expectedLibraryPath")
                }
            )
        }
        val refusal = when (val inspection = inspect(File(core.path))) {
            is ElfInspection.Accepted -> null
            is ElfInspection.NotElf, is ElfInspection.Truncated ->
                CoreInstallMessages.refusingToLoadNotElf(core.path)
            is ElfInspection.WrongMachine ->
                CoreInstallMessages.refusingToLoad(core.path, inspection.machine)
            is ElfInspection.WrongClass -> CoreInstallMessages.refusingToLoadNotElf(core.path)
        }
        if (refusal != null) {
            return PortBoot.Failed(
                title = "$libraryName was not loaded",
                detail = buildString {
                    append(refusal)
                    append("\n\n")
                    append("Device ABI: $deviceAbi\n")
                    append("Installed library: ${core.path}\n")
                    append("Expected library: $expectedLibraryPath")
                }
            )
        }
        val symbol = libraryName.removePrefix("lib").removeSuffix(".so")
        return try {
            load(symbol)
            PortBoot.Running
        } catch (missing: UnsatisfiedLinkError) {
            PortBoot.Failed(
                title = "$libraryName could not be loaded",
                detail = buildString {
                    append("The core is installed at ${core.path}, but Android could not load ")
                    append("$libraryName for this device.\n\n")
                    append("Device ABI: $deviceAbi\n")
                    append("Expected library: $expectedLibraryPath\n\n")
                    append("Install a Colosseum build that includes $libraryName for $deviceAbi, ")
                    append("then open the game again.")
                }
            )
        } catch (_: SecurityException) {
            PortBoot.Failed(
                title = "$libraryName could not be loaded",
                detail = "Android refused to load $libraryName from ${core.path}.\n\n" +
                    "Device ABI: $deviceAbi\n" +
                    "Expected library: $expectedLibraryPath\n\n" +
                    "Reinstall the app from a build that includes the native port."
            )
        }
    }
}

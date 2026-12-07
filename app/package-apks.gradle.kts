import com.android.bundle.Commands.BuildApksResult
import com.android.bundle.Targeting.SdkVersionTargeting
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

val hasReleaseSigning = project.extensions.extraProperties["hasReleaseSigningForApks"] as Boolean
val applicationId = project.extensions.extraProperties["applicationIdForApks"] as String

listOf("standard" to "Standard", "legacy" to "Legacy").forEach { (flavorLower, flavorCap) ->
    listOf("Debug" to "debug", "Release" to "release").forEach { (buildCap, buildLower) ->
        val isSigningConfigured = (buildLower == "debug") || hasReleaseSigning
        val variantCamel = "$flavorLower$buildCap"
        val variantCap = "$flavorCap$buildCap"
        val packageApks = tasks.register("package${variantCap}Apks") {
            onlyIf { isSigningConfigured }
            dependsOn("makeApkFromBundleFor$variantCap")
            mustRunAfter("package$variantCap", "create${variantCap}ApkListingFileRedirect")
            val inputApks = layout.buildDirectory.file(
                "intermediates/apks_from_bundle/$variantCamel/makeApkFromBundleFor$variantCap/bundle.apks",
            )
            val outputApks = layout.buildDirectory.file(
                "outputs/apks/$flavorLower/$buildLower/app-$flavorLower-$buildLower.apks",
            )
            inputs.file(inputApks)
            outputs.file(outputApks)
            doLast {
                val inFile = inputApks.get().asFile
                val outFile = outputApks.get().asFile
                outFile.parentFile.mkdirs()

                ZipFile(inFile).use { zipIn ->
                    val tocEntry = zipIn.getEntry("toc.pb")
                        ?: error("Missing toc.pb in ${inFile.absolutePath}")
                    val originalToc = zipIn.getInputStream(tocEntry).use { BuildApksResult.parseFrom(it) }
                    val primaryVariant = originalToc.getVariant(0)
                    val pathRemap = LinkedHashMap<String, String>()

                    val remappedApkSets = primaryVariant.apkSetList.map { apkSet ->
                        val remappedDescriptions = apkSet.apkDescriptionList.map { desc ->
                            val newPath = if (desc.hasSplitApkMetadata() && desc.splitApkMetadata.isMasterSplit) {
                                "splits/$applicationId-base.apk"
                            } else {
                                val splitId = desc.splitApkMetadata.splitId.ifEmpty {
                                    desc.path.substringAfterLast('/').removePrefix("base-")
                                }
                                "splits/$splitId.apk"
                            }
                            pathRemap[desc.path] = newPath
                            desc.toBuilder().setPath(newPath).build()
                        }
                        apkSet.toBuilder()
                            .clearApkDescription()
                            .addAllApkDescription(remappedDescriptions)
                            .build()
                    }

                    val cleanVariant = primaryVariant.toBuilder()
                        .setTargeting(
                            primaryVariant.targeting.toBuilder()
                                .setSdkVersionTargeting(
                                    SdkVersionTargeting.newBuilder()
                                        .addValue(primaryVariant.targeting.sdkVersionTargeting.getValue(0))
                                        .build(),
                                )
                                .build(),
                        )
                        .clearVariantNumber()
                        .clearApkSet()
                        .addAllApkSet(remappedApkSets)
                        .build()
                    val cleanToc = originalToc.toBuilder()
                        .clearVariant()
                        .addVariant(cleanVariant)
                        .clearLocalTestingInfo()
                        .build()

                    ZipOutputStream(outFile.outputStream().buffered()).use { zipOut ->
                        fun writeStoredEntry(name: String, bytes: ByteArray) {
                            val crc = CRC32().apply { update(bytes) }.value
                            val entry = ZipEntry(name).apply {
                                method = ZipEntry.STORED
                                size = bytes.size.toLong()
                                compressedSize = bytes.size.toLong()
                                this.crc = crc
                                time = 347158860000L
                            }
                            zipOut.putNextEntry(entry)
                            zipOut.write(bytes)
                            zipOut.closeEntry()
                        }

                        writeStoredEntry("toc.pb", cleanToc.toByteArray())
                        for ((oldPath, newPath) in pathRemap) {
                            val entry = zipIn.getEntry(oldPath)
                                ?: error("Missing split entry $oldPath in ${inFile.absolutePath}")
                            val bytes = zipIn.getInputStream(entry).use { it.readBytes() }
                            writeStoredEntry(newPath, bytes)
                        }
                    }
                }
            }
        }
        if (isSigningConfigured) {
            tasks.matching { it.name == "assemble$variantCap" }.configureEach {
                finalizedBy(packageApks)
            }
        }
    }
}

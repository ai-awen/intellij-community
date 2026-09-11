// Copyright 2000-2025 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
package org.jetbrains.intellij.build

import OpenSourceCommunityInstallersBuildTarget
import com.intellij.openapi.application.PathManager
import com.intellij.platform.buildScripts.testFramework.createBuildOptionsForTest
import com.intellij.platform.buildScripts.testFramework.runEssentialPluginsTest
import com.intellij.platform.buildScripts.testFramework.runTestBuild
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.io.path.inputStream
import org.jetbrains.intellij.build.BuildPaths.Companion.COMMUNITY_ROOT
import org.jetbrains.intellij.build.impl.createBuildContext
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInfo
import java.nio.file.Files
import java.util.zip.ZipInputStream

class IdeaCommunityBuildTest {
  @Test
  fun build(testInfo: TestInfo) {
    val homePath = PathManager.getHomeDirFor(javaClass)!!
    val productProperties = IdeaCommunityProperties(COMMUNITY_ROOT.communityRoot)
    runTestBuild(
      homeDir = COMMUNITY_ROOT.communityRoot,
      testInfo = testInfo,
      productProperties = productProperties,
    ) {
      it.classOutDir = it.classOutDir ?: "$homePath/out/classes"
      /**
       * [com.intellij.platform.buildScripts.testFramework.customizeBuildOptionsForTest] modified [BuildOptions.buildStepsToSkip]
       * which should never be changed for this test because it's expected to match the production behavior
       */
      it.buildStepsToSkip = OpenSourceCommunityInstallersBuildTarget.OPTIONS.buildStepsToSkip +
                            // no need to publish TeamCity artifacts from a test
                            BuildOptions.TEAMCITY_ARTIFACTS_PUBLICATION_STEP
    }
  }

  @Test
  fun jpsStandalone(testInfo: TestInfo) {
    BuildLifetime().use { lifetime ->

      val homePath = PathManager.getHomeDirFor(javaClass)!!
      runBlocking(Dispatchers.Default) {
        runTestBuild(
          testInfo = testInfo,
          context = {
            val productProperties = IdeaCommunityProperties(COMMUNITY_ROOT.communityRoot)
            val options = createBuildOptionsForTest(
              productProperties = productProperties,
              homeDir = homePath,
              skipDependencySetup = true,
              testInfo = testInfo,
            )
            createBuildContext(projectHome = homePath,
                               productProperties = productProperties,
                               setupTracer = false,
                               options = options,
                               lifetime = lifetime)
          },
        ) {
          val targetDir = it.paths.artifactDir.resolve("jps")
          buildCommunityStandaloneJpsBuilder(targetDir = targetDir, context = it)
          val artifact = targetDir.resolve("standalone-jps-${it.fullBuildNumber}.zip")
          ZipInputStream(artifact.inputStream()).use { zipInputStream ->
            assertTrue(
              generateSequence { zipInputStream.nextEntry }.any { entry ->
                val fileName = entry.name.substringAfterLast('/')
                fileName == "zstd-jni.jar"
              },
              "zstd-jni must be included in $artifact",
            )
          }
        }
      }

    }
  }

  @Test
  fun communityProductBindsChineseLanguagePack() {
    assertThat(COMMUNITY_CHINESE_LOCALE_VM_OPTIONS).containsExactly(
      "-Didea.default.locale=zh-CN",
      "-Didea.plugins.honor.until.build=false",
    )
  }

  @Test
  fun languagePackPluginDirFindsNestedPluginLayout() {
    val root = Files.createTempDirectory("languagePackPluginDir")
    val pluginDir = root.resolve("zh")
    Files.createDirectories(pluginDir.resolve("lib"))
    Files.writeString(pluginDir.resolve("lib/zh.jar"), "placeholder")
    assertEquals(pluginDir, findLanguagePackPluginDir(root))
  }

  @Test
  fun resolveLocalChineseLanguagePackReadsConfigDirectory() {
    val communityHome = Files.createTempDirectory("communityHome")
    val pluginDir = communityHome.resolve("config/localization-zh")
    Files.createDirectories(pluginDir.resolve("lib"))
    Files.writeString(pluginDir.resolve("lib/zh.jar"), "placeholder")
    assertEquals(pluginDir, resolveLocalChineseLanguagePack(communityHome) { error("zip extract is not used") })
  }

  @Test
  fun resolveLocalChineseLanguagePackReturnsNullWhenMissing() {
    val communityHome = Files.createTempDirectory("communityHomeWithoutPack")
    assertThat(resolveLocalChineseLanguagePack(communityHome) { error("zip extract is not used") }).isNull()
  }

  @Test
  fun `essential plugins depend only on essential plugins`() {
    val homePath = PathManager.getHomeDirFor(javaClass)!!
    runEssentialPluginsTest(
      homePath = homePath,
      productProperties = IdeaCommunityProperties(COMMUNITY_ROOT.communityRoot),
      buildTools = ProprietaryBuildTools.DUMMY,
    )
  }
}

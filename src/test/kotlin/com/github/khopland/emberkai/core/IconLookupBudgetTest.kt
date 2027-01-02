package com.github.khopland.emberkai.core

import com.github.khopland.emberkai.IconProviderTestCase
import com.github.khopland.emberkai.lens.FeatureName
import com.github.khopland.emberkai.lens.IconLens
import com.github.khopland.emberkai.lens.LensSnapshot
import com.github.khopland.emberkai.lens.VerticalSliceLens
import com.github.khopland.emberkai.node.StereotypeBadgeIcon
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.util.PathUtil
import java.io.IOException

/**
 * Icon lookups run on hot UI paths, so every new rule or badge has to stay cheap. This resolves a
 * synthetic monorepo and fails when the average lookup exceeds a fixed budget. Budgets are roughly
 * ten times the times measured on a developer laptop, which absorbs slower and noisier CI runners
 * while still catching a rule that starts reading file contents on every warm lookup.
 *
 * Both budgets share one corpus: building it is the expensive part of this test, and the checks
 * only need the files to exist, not to be PSI.
 */
internal class IconLookupBudgetTest : IconProviderTestCase() {
    fun testHotPathsStayWithinBudget() {
        val files = corpus()

        // The first pass reads content and fills caches; later passes must be served from them.
        val cold = timeNanos { files.forEach { IconResolver.resolve(it, project) } } / files.size
        val warm = bestOf(WARM_PASSES) { files.forEach { IconResolver.resolve(it, project) } } / files.size

        assertTrue("Cold lookup averaged ${cold}ns, budget ${COLD_BUDGET_NS}ns", cold <= COLD_BUDGET_NS)
        assertTrue("Warm lookup averaged ${warm}ns, budget ${WARM_BUDGET_NS}ns", warm <= WARM_BUDGET_NS)

        assertTrue(
            "The corpus exercises the NestJS stereotype path",
            files.any { it.extension == "ts" && IconResolver.resolve(it, project) is StereotypeBadgeIcon },
        )
        assertTrue(
            "The corpus exercises the Python stereotype path",
            files.any { it.extension == "py" && IconResolver.resolve(it, project) is StereotypeBadgeIcon },
        )

        assertTrue(
            "The corpus exercises the React stereotype path",
            files.any { it.name == "useOrders.ts" && IconResolver.resolve(it, project) is StereotypeBadgeIcon },
        )

        val fileCount = files.count { !it.isDirectory }
        val lens = bestOf(LENS_PASSES) {
            runReadAction { LensSnapshot.collect(project, IconLens.PRODUCTION_BLAST_RADIUS) }
        } / fileCount

        assertTrue("Lens snapshot averaged ${lens}ns per file, budget ${LENS_BUDGET_NS}ns", lens <= LENS_BUDGET_NS)

        val slice = VerticalSliceLens(FeatureName.of(listOf("orders"))!!)
        val sliced = bestOf(LENS_PASSES) { runReadAction { LensSnapshot.collect(project, slice) } } / fileCount
        assertTrue("Vertical slice averaged ${sliced}ns per file, budget ${LENS_BUDGET_NS}ns", sliced <= LENS_BUDGET_NS)
    }

    /**
     * Twenty services with a typical mix of tool files, plain files, and their folders.
     *
     * The files are created straight in the in-memory temp file system. `addFileToProject` would
     * also build a PSI file and drop the PSI caches for every entry, which the lookups never touch.
     */
    private fun corpus(): List<VirtualFile> {
        val entries = LinkedHashMap<String, String>()
        fun add(path: String, content: String) {
            entries[path] = content
        }
        for (service in 0 until SERVICES) {
            val root = "services/svc$service"
            add("$root/build.gradle.kts", "plugins { id(\"org.springframework.boot\") }")
            add("$root/src/main/resources/application.yml", "server: {}")
            add("$root/src/main/resources/application-prod.yml", "server: {}")
            add("$root/k8s/deployment.yaml", "apiVersion: apps/v1\nkind: Deployment\n")
            add("$root/k8s/service.yaml", "apiVersion: v1\nkind: Service\n")
            add("$root/openapi.yaml", "openapi: 3.1.0\ninfo: {title: API}")
            add("$root/.env.production", "A=1")
            add("$root/docker-compose.prod.yml", "services: {}")
            for (version in 1..10) add("$root/db/migration/V${version}__step.sql", "select 1")
            for (index in 0 until 20) add("$root/docs/note$index.md", "# note")
            for (index in 0 until 20) add("$root/data/item$index.json", "{}")

            // A NestJS API with a Next.js front end: stereotypes read package.json and NestJS sources.
            val node = "apps/node$service"
            add("$node/package.json", """{ "dependencies": { "@nestjs/common": "11.0.0", "next": "16.0.0" } }""")
            add("$node/.npmrc", "//registry.npmjs.org/:_authToken=\${NPM_TOKEN}\n")
            add("$node/app/page.tsx", "export default function Page() { return null }\n")
            add("$node/app/api/orders/route.ts", "export async function GET() {}\n")
            add("$node/src/orders.controller.ts", "import { Controller } from '@nestjs/common';\n@Controller('orders')\nexport class Orders {}\n")
            add("$node/src/orders.service.ts", "import { Injectable } from '@nestjs/common';\n@Injectable()\nexport class Orders {}\n")
            for (index in 0 until 10) add("$node/src/model$index.ts", "export interface Model$index { id: string }\n")

            // A TanStack front end: React roles read every source in the package.
            val react = "apps/react$service"
            add("$react/package.json", """{ "dependencies": { "react": "19.0.0", "@tanstack/react-query": "5.0.0" } }""")
            add("$react/src/useOrders.ts", "import { useQuery } from '@tanstack/react-query';\nexport const useOrders = () => useQuery({})\n")
            for (index in 0 until 10) add("$react/src/Card$index.tsx", "export function Card$index() { return <div>$index</div> }\n")

            // A FastAPI service: stereotypes read pyproject.toml and the modules beside it.
            val python = "py/svc$service"
            add("$python/pyproject.toml", "[project]\ndependencies = [\"fastapi\", \"sqlalchemy\"]\n")
            add("$python/app/routes.py", "from fastapi import APIRouter\nrouter = APIRouter()\n\n@router.get('/')\ndef index(): ...\n")
            add("$python/app/models.py", "from app.db import Base\nimport sqlalchemy\n\nclass Order(Base):\n    __tablename__ = 'orders'\n")
            for (index in 0 until 10) add("$python/app/util$index.py", "def helper$index():\n    return $index\n")
        }

        val root = myFixture.tempDirFixture.findOrCreateDir("")
        val files = WriteAction.computeAndWait<List<VirtualFile>, IOException> {
            val directories = hashMapOf("" to root)
            fun directory(path: String): VirtualFile = directories.getOrPut(path) {
                val name = PathUtil.getFileName(path)
                val parent = directory(PathUtil.getParentPath(path))
                parent.findChild(name) ?: parent.createChildDirectory(this, name)
            }
            entries.map { (path, content) ->
                val file = directory(PathUtil.getParentPath(path)).createChildData(this, PathUtil.getFileName(path))
                VfsUtil.saveText(file, content)
                file
            }
        }
        IndexingTestUtil.waitUntilIndexesAreReady(project)

        val directories = files.flatMap { generateSequence(it.parent) { parent -> parent.parent }.take(4).toList() }
        return files + directories.distinct()
    }

    private inline fun bestOf(passes: Int, block: () -> Unit): Long = (1..passes).minOf { timeNanos(block) }

    private inline fun timeNanos(block: () -> Unit): Long {
        val start = System.nanoTime()
        block()
        return System.nanoTime() - start
    }

    private companion object {
        const val SERVICES = 20
        const val WARM_PASSES = 5
        const val LENS_PASSES = 3

        // Measured on an Apple Silicon laptop: cold ~58µs, warm ~5µs, lens ~3µs per file.
        const val COLD_BUDGET_NS = 600_000L
        const val WARM_BUDGET_NS = 50_000L
        const val LENS_BUDGET_NS = 30_000L
    }
}

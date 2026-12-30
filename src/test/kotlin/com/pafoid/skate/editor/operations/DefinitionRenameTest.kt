package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.WalletComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.gameplay.currency.CurrencyDefinition
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.currency.ShopDefinition
import com.pafoid.skate.engine.gameplay.currency.ShopEntry
import com.pafoid.skate.engine.gameplay.currency.ShopSet
import com.pafoid.skate.engine.gameplay.quests.ObjectiveDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestDefinition
import com.pafoid.skate.engine.gameplay.quests.QuestReward
import com.pafoid.skate.engine.gameplay.quests.QuestSet
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.ShopWidget
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class DefinitionRenameTest {
    private val dir = createTempDirectory("skate-rename").toFile()
    private val session = run {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Ops", dir, settings, prefabs).getOrThrow()
        headlessEditorSession(File(project.projectPath).parentFile)
    }
    private val root = session.project.getProjectDirectory()
    private val serializer = session.engine.serializer
    private val closed = File(ProjectLayout.scenesDir(root), "Closed.scene")

    @AfterEach
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun call(op: Operation<*>, args: String): OpResult =
        op.invoke(session, Json.parseToJsonElement(args).jsonObject)

    private fun changed(op: Operation<*>, args: String): OpResult =
        call(op, args).also { assertTrue(it.changed, it.toString()) }

    private fun addOpen(go: GameObject) = go.also { session.scenes.first().addChild(it) }

    private fun writeClosed(vararg objects: GameObject) {
        val scene = Scene("Closed").apply { objects.forEach(::addChild) }
        closed.writeText(serializer.encodeFile(FileKind.SCENE, scene))
    }

    private fun readClosed(): List<GameObject> =
        serializer.decodeFile<Scene>(FileKind.SCENE, closed.readText()).children

    @Test
    fun Quest_KeepsRequirementsRewardsAndSkills_AndUndoes() {
        val quests = QuestSet(
            listOf(
                QuestDefinition("quest_1", "t", "d", rewards = listOf(QuestReward("xp", amount = 50))),
                QuestDefinition("next", "t", "d", requires = listOf("quest_1")),
            ),
        )
        val skill = SkillDefinition("dash", "tree", "n", "d", requiresQuests = listOf("quest_1"))
        val skills = SkillSet(trees = listOf(SkillTree("tree", "n")), skills = listOf(skill))
        QuestOps.file(session).writeText(quests.encode())
        SkillOps.file(session).writeText(skills.encode())
        File(root, "Assets/Scripts/uses.lua").apply { parentFile.mkdirs() }.writeText("ctx.quests.start('quest_1')")

        val result = changed(QuestOps.rename, """{"quest":"quest_1","id":"find_key"}""") as OpResult.Ok

        val scripts = result.data.jsonObject.getValue("scripts").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("Assets/Scripts/uses.lua"), scripts)
        val saved = QuestSet.decode(QuestOps.file(session).readText()).quests
        assertEquals(listOf("find_key", "next"), saved.map { it.id })
        assertEquals(listOf("find_key"), saved[1].requires)
        assertEquals(quests.quests[0].rewards, saved[0].rewards)
        assertEquals(listOf("find_key"), SkillSet.decode(SkillOps.file(session).readText()).skills[0].requiresQuests)
        assertEquals(listOf("find_key"), SkillOps.service(session).set.skills[0].requiresQuests)

        assertTrue(session.undo())
        assertEquals(quests.quests, QuestOps.service(session).all)
        assertEquals(skills, SkillOps.service(session).set)
    }

    @Test
    fun Objective_IsRenamedInItsQuestOnly() {
        val objectives = listOf(ObjectiveDefinition("objective_1", "o"))
        val quests = listOf("a", "b").map { QuestDefinition(it, "t", "d", objectives) }
        QuestOps.file(session).writeText(QuestSet(quests).encode())

        changed(QuestOps.rename, """{"quest":"a","objective":"objective_1","id":"collect"}""")

        assertEquals(listOf("collect", "objective_1"), QuestOps.service(session).all.map { it.objectives.single().id })
    }

    @Test
    fun Currency_KeepsPricesAndWallets_AndUndoes() {
        CurrencyOps.currenciesFile(session)
            .writeText(CurrencySet(listOf(CurrencyDefinition("currency_1", "c"))).encode())
        val price = mapOf("currency_1" to 5L)
        ShopOps.file(session)
            .writeText(ShopSet(listOf(ShopDefinition("s", "n", listOf(ShopEntry("hat", price))))).encode())
        fun wallet(amount: Long) = GameObject("Chest").apply {
            addComponent(WalletComponent(mutableMapOf("currency_1" to amount)))
        }
        val open = addOpen(wallet(7L))
        writeClosed(wallet(9L))

        changed(CurrencyOps.rename, """{"currency":"currency_1","id":"coins"}""")

        assertEquals(mapOf("coins" to 5L), ShopOps.service(session).all.single().entries.single().price)
        assertEquals(mapOf("coins" to 7L), open.getComponent<WalletComponent>()?.balances?.toMap())
        assertEquals(mapOf("coins" to 9L), readClosed().single().getComponent<WalletComponent>()?.balances?.toMap())
        assertTrue(session.undo())
        assertEquals(price, ShopOps.service(session).all.single().entries.single().price)
        assertEquals(mapOf("currency_1" to 7L), open.getComponent<WalletComponent>()?.balances?.toMap())
        assertTrue("currency_1" in closed.readText())
    }

    @Test
    fun Shop_KeepsItsWidgets() {
        ShopOps.file(session).writeText(ShopSet(listOf(ShopDefinition("shop_1", "n"))).encode())
        val open = addOpen(ShopWidget.create("shop_1"))
        writeClosed(ShopWidget.create("shop_1"), GameObject("Shop_shop_1"))

        changed(ShopOps.rename, """{"shop":"shop_1","id":"bakery"}""")

        assertEquals("bakery", ShopWidget.shopOf(open))
        assertEquals(listOf("Shop_bakery", "Shop_shop_1"), readClosed().map { it.name })
    }

    @Test
    fun Weapon_StaysWithTheCharactersThatCarryIt() {
        WeaponOps.weaponsFile(session)
            .writeText(WeaponSet(listOf("weapon_1", "knife").map(::WeaponDefinition)).encode())
        fun player(name: String) = GameObject(name).apply {
            val carried = mutableListOf("knife", "weapon_1")
            addComponent(WeaponHolderComponent(carried, 1, magazines = mutableMapOf("weapon_1" to 3)))
            addChild(GameObject("Model").apply { addComponent(HeldWeaponComponent("weapon_1")) })
        }
        val open = addOpen(player("Open"))
        val prefabFile = File(ProjectLayout.assetsDir(root), "Prefabs/Guard.prefab")
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("Guard", player("Guard")), prefabFile)
        val overrides = mutableMapOf(
            "|WeaponHolderComponent#0|weapons" to Json.parseToJsonElement("""["weapon_1"]"""),
            "Model#0|HeldWeaponComponent#0|weaponId" to JsonPrimitive("weapon_1"),
        )
        writeClosed(player("Closed").apply { addComponent(PrefabInstance("Guard", overrides)) })

        changed(WeaponOps.rename, """{"weapon":"weapon_1","id":"pistol"}""")

        for (go in listOf(open, readClosed().single())) {
            val holder = requireNotNull(go.getComponent<WeaponHolderComponent>())
            assertEquals(listOf("knife", "pistol"), holder.weapons.toList(), go.name)
            assertEquals("pistol", holder.activeId)
            assertEquals(mapOf("pistol" to 3), holder.magazines.toMap())
            assertEquals("pistol", go.children.single().getComponent<HeldWeaponComponent>()?.weaponId)
        }
        assertFalse("weapon_1" in closed.readText())
        assertFalse("weapon_1" in prefabFile.readText())
        assertTrue(session.undo())
        assertEquals("weapon_1", open.getComponent<WeaponHolderComponent>()?.activeId)
        assertTrue("weapon_1" in prefabFile.readText())
    }

    @Test
    fun Skill_StaysWithTheCharactersThatHaveIt_AndUndoes() {
        fun skill(id: String, column: Int) = SkillDefinition(id, "tree", "n", "d", column = column)
        val set = SkillSet(
            listOf(SkillTree("tree", "n")),
            listOf(
                skill("dash", 0),
                skill("dash_2", 1).copy(requires = listOf(SkillRequirement("dash"))),
                skill("block", 2).copy(excludes = listOf("dash")),
            ),
        )
        SkillOps.file(session).writeText(set.encode())
        File(root, "Assets/Scripts/uses.lua").apply { parentFile.mkdirs() }.writeText("ctx.skills.use('dash')")
        fun player(name: String) = GameObject(name).apply {
            val slots = mutableListOf("dash=dash", "skill.slot2=dash_2")
            addComponent(SkillsComponent(granted = mutableListOf("dash_2", "dash"), slots = slots))
        }
        val open = addOpen(player("Open"))
        val prefabFile = File(ProjectLayout.assetsDir(root), "Prefabs/Guard.prefab")
        PrefabStore(serializer).save(PrefabService(serializer).createAsset("Guard", player("Guard")), prefabFile)
        val overrides = mutableMapOf(
            "|SkillsComponent#0|slots" to Json.parseToJsonElement("""["skill.slot1=dash"]"""),
            "|SkillsComponent#0|granted" to Json.parseToJsonElement("""["dash"]"""),
        )
        writeClosed(player("Closed").apply { addComponent(PrefabInstance("Guard", overrides)) })
        val filesBefore = listOf(closed, prefabFile).map { it.readText() }

        val result = changed(SkillOps.rename, """{"skill":"dash","id":"rush"}""") as OpResult.Ok

        val scripts = result.data.jsonObject.getValue("scripts").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("Assets/Scripts/uses.lua"), scripts)
        val saved = SkillSet.decode(SkillOps.file(session).readText()).skills
        assertEquals(listOf("rush", "dash_2", "block"), saved.map { it.id })
        assertEquals("rush", saved[1].requires.single().skill)
        assertEquals(listOf("rush"), saved[2].excludes)
        val guard = PrefabService(serializer).instantiate(PrefabStore(serializer).load(prefabFile))
        val character = readClosed().single()
        for (go in listOf(open, character, guard)) {
            val skills = requireNotNull(go.getComponent<SkillsComponent>())
            assertEquals(listOf("dash_2", "rush"), skills.granted.toList(), go.name)
            assertEquals(listOf("dash=rush", "skill.slot2=dash_2"), skills.slots.toList(), go.name)
        }
        val renamedOverrides = character.getComponent<PrefabInstance>()?.overrides?.values?.map { it.toString() }
        assertEquals(listOf("""["skill.slot1=rush"]""", """["rush"]"""), renamedOverrides)

        assertTrue(session.undo())
        val restored = requireNotNull(open.getComponent<SkillsComponent>())
        assertEquals(listOf("dash_2", "dash"), restored.granted.toList())
        assertEquals(listOf("dash=dash", "skill.slot2=dash_2"), restored.slots.toList())
        assertEquals(filesBefore, listOf(closed, prefabFile).map { it.readText() })
        assertEquals(set, SkillOps.service(session).set)
    }

    @Test
    fun RefusedRename_ChangesNothing() {
        val set = CurrencySet(listOf("a", "b").map { CurrencyDefinition(it, "c") }).encode()
        CurrencyOps.currenciesFile(session).writeText(set)
        closed.writeText("""{"a": """)
        for (args in listOf("a" to "b", "a" to " ", "a" to "x=1", "zz" to "c", "a" to "c")) {
            val result = call(CurrencyOps.rename, """{"currency":"${args.first}","id":"${args.second}"}""")
            assertTrue(result is OpResult.Failed, "$args: $result")
        }
        assertEquals(set, CurrencyOps.currenciesFile(session).readText())
    }
}

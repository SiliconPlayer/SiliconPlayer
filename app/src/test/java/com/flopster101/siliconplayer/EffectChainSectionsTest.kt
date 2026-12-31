package com.flopster101.siliconplayer

import com.flopster101.siliconplayer.audio.EffectChain
import com.flopster101.siliconplayer.audio.EffectChainScopeTarget.Core
import com.flopster101.siliconplayer.audio.EffectChainScopeTarget.Global
import com.flopster101.siliconplayer.audio.EffectChainScopeTarget.Playlist
import com.flopster101.siliconplayer.audio.EffectChainScopeTarget.Song
import com.flopster101.siliconplayer.audio.EffectChainSection
import com.flopster101.siliconplayer.audio.EffectNode
import com.flopster101.siliconplayer.audio.EffectNodeIds
import com.flopster101.siliconplayer.audio.NodeOptions
import com.flopster101.siliconplayer.audio.resolveEffectiveEffectChain
import com.flopster101.siliconplayer.audio.resolveEnabledEffectSections
import org.junit.Assert.assertEquals
import org.junit.Test

class EffectChainSectionsTest {
    private val chipgoodizer = EffectNode(EffectNodeIds.CHIPGOODIZER)
    private val reverb = EffectNode(EffectNodeIds.OPENMPT_REVERB)
    private val global = EffectChainSection(EffectChain(nodes = listOf(reverb)))
    private val decoder = EffectChainSection(EffectChain(nodes = listOf(chipgoodizer)))

    @Test
    fun emptySongSectionKeepsDecoderEffects() {
        val sections = mapOf(Global to global, Core to decoder, Song to EffectChainSection())

        assertEquals(listOf(chipgoodizer, reverb), resolveEffectiveEffectChain(sections).nodes)
    }

    @Test
    fun existingEmptySongOverrideCanReEnableDecoderAlone() {
        val legacyDecoder = EffectChainSection.fromLegacyChain(decoder.chain, Core)
        val legacySong = EffectChainSection.fromLegacyChain(EffectChain.Empty, Song)
        val sections = mapOf(Global to global, Core to legacyDecoder, Song to legacySong)

        assertEquals(EffectChain.Empty, resolveEffectiveEffectChain(sections))
        val song = legacySong.copy(enabledSections = legacySong.enabledSections + (Core to true))
        assertEquals(decoder.chain, resolveEffectiveEffectChain(sections + (Song to song)))
        assertEquals(decoder.chain, resolveEffectiveEffectChain(sections - Song))
    }

    @Test
    fun songCanOverrideOneChoiceWhileInheritingOtherSections() {
        val sections = mapOf(
            Global to global,
            Core to decoder.copy(enabledSections = mapOf(Global to false)),
            Playlist to EffectChainSection(enabledSections = mapOf(Core to false)),
            Song to EffectChainSection(enabledSections = mapOf(Core to true))
        )

        assertEquals(setOf(Core, Playlist, Song), resolveEnabledEffectSections(sections, through = Core))
        assertEquals(setOf(Playlist, Song), resolveEnabledEffectSections(sections, through = Playlist))
        assertEquals(setOf(Core, Playlist, Song), resolveEnabledEffectSections(sections))
        assertEquals(decoder.chain, resolveEffectiveEffectChain(sections))
        assertEquals(EffectChain.Empty, resolveEffectiveEffectChain(sections, bypassAll = true))
    }

    @Test
    fun decoderCanSkipSongEffectsUntilASongExplicitlyEnablesThem() {
        val song = EffectChainSection(EffectChain(nodes = listOf(reverb)))
        val sections = mapOf(Global to global, Core to decoder, Song to song)
        val decoderWithSongBypass = decoder.copy(enabledSections = mapOf(Song to false))

        assertEquals(listOf(reverb, chipgoodizer, reverb), resolveEffectiveEffectChain(sections).nodes)
        val withBypass = sections + (Core to decoderWithSongBypass)
        assertEquals(listOf(chipgoodizer, reverb), resolveEffectiveEffectChain(withBypass).nodes)
        val withSongOverride = withBypass + (Song to song.copy(enabledSections = mapOf(Song to true)))
        assertEquals(listOf(reverb, chipgoodizer, reverb), resolveEffectiveEffectChain(withSongOverride).nodes)
    }

    @Test
    fun keepsInputAndMasterOptionsAtTheirSectionBoundaries() {
        val song = EffectChainSection(
            EffectChain(
                input = NodeOptions(gainDb = 2f),
                nodes = listOf(chipgoodizer),
                master = NodeOptions(mono = true, gainDb = -3f)
            )
        )
        val global = global.copy(
            chain = global.chain.copy(input = NodeOptions(gainDb = 4f), master = NodeOptions(gainDb = -1f))
        )
        val chain = resolveEffectiveEffectChain(mapOf(Global to global, Song to song))

        assertEquals(song.chain.input, chain.input)
        assertEquals(global.chain.master, chain.master)
        assertEquals(listOf(chipgoodizer.id, EffectNodeIds.GAIN, EffectNodeIds.GAIN, reverb.id), chain.nodes.map { it.id })
        assertEquals(song.chain.master, chain.nodes[1].options)
        assertEquals(mapOf("gainDb" to -3f), chain.nodes[1].params)
        assertEquals(mapOf("gainDb" to 4f), chain.nodes[2].params)
    }
}

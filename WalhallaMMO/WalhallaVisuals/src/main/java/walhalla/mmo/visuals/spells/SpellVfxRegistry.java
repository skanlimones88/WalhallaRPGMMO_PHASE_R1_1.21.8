package walhalla.mmo.visuals.spells;

import org.bukkit.Particle;
import org.bukkit.Sound;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Registry mapping {@code spellId} → {@link SpellVfxProfile}.
 *
 * The five profiles below correspond to the most representative spells found
 * in WalhallaSpells' {@code SpellRegistry}:
 *   - fuego_bola        (Fireball — projectile + impact)
 *   - hielo_lanza       (Ice Lance — arrow projectile + impact)
 *   - rayo_descarga     (Lightning strike — instant single-target)
 *   - arcano_proyectil  (Arcane bolt — instant)
 *   - arcano_escudo     (Arcane shield — self-buff, no impact)
 */
public final class SpellVfxRegistry {

    private final Map<String, SpellVfxProfile> byId;

    public SpellVfxRegistry() {
        Map<String, SpellVfxProfile> m = new HashMap<>();

        m.put("fuego_bola", new SpellVfxProfile(
            /* castParticle   */ Particle.FLAME,
            /* castSound      */ Sound.ENTITY_BLAZE_SHOOT,
            /* trailParticle  */ Particle.FLAME,
            /* impactParticle */ Particle.LAVA,
            /* impactSound    */ Sound.ENTITY_GENERIC_EXPLODE
        ));

        m.put("hielo_lanza", new SpellVfxProfile(
            /* castParticle   */ Particle.SNOWFLAKE,
            /* castSound      */ Sound.BLOCK_GLASS_BREAK,
            /* trailParticle  */ Particle.ITEM_SNOWBALL,
            /* impactParticle */ Particle.SNOWFLAKE,
            /* impactSound    */ Sound.BLOCK_POWDER_SNOW_BREAK
        ));

        m.put("rayo_descarga", new SpellVfxProfile(
            /* castParticle   */ Particle.ELECTRIC_SPARK,
            /* castSound      */ Sound.ENTITY_LIGHTNING_BOLT_THUNDER,
            /* trailParticle  */ null,
            /* impactParticle */ Particle.ELECTRIC_SPARK,
            /* impactSound    */ Sound.ENTITY_LIGHTNING_BOLT_IMPACT
        ));

        m.put("arcano_proyectil", new SpellVfxProfile(
            /* castParticle   */ Particle.ENCHANT,
            /* castSound      */ Sound.ENTITY_ILLUSIONER_CAST_SPELL,
            /* trailParticle  */ null,
            /* impactParticle */ Particle.WITCH,
            /* impactSound    */ Sound.ENTITY_EVOKER_CAST_SPELL
        ));

        m.put("arcano_escudo", new SpellVfxProfile(
            /* castParticle   */ Particle.END_ROD,
            /* castSound      */ Sound.BLOCK_BEACON_ACTIVATE,
            /* trailParticle  */ null,
            /* impactParticle */ null,
            /* impactSound    */ null
        ));

        this.byId = Collections.unmodifiableMap(m);
    }

    public Optional<SpellVfxProfile> get(String spellId) {
        if (spellId == null) return Optional.empty();
        return Optional.ofNullable(byId.get(spellId.toLowerCase(java.util.Locale.ROOT)));
    }

    public boolean has(String spellId) {
        return spellId != null && byId.containsKey(spellId.toLowerCase(java.util.Locale.ROOT));
    }
}

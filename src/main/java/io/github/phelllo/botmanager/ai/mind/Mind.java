package io.github.phelllo.botmanager.ai.mind;

import io.github.phelllo.botmanager.combat.BotTargeting;
import io.github.phelllo.botmanager.config.BotConfig;
import io.github.phelllo.botmanager.entity.BotEntity;
import io.github.phelllo.botmanager.world.BotManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The decision layer of one bot. The commands a player gives (follow, stay, guard...) say what the bot
 * is for; the mind decides how it does it: it looks at the situation, weighs it against the bot's
 * personality and what it has learned, and picks a posture. It is expensive only when it scans, and it
 * scans rarely (every few ticks, less often when many bots are loaded).
 */
public final class Mind {
    public enum Intent {
        FIGHT("Fighting"), PROTECT("Protecting you"), RECOVER("Recovering"), REGROUP("Regrouping"), EXPLORE("Exploring"),
        SOCIAL("Staying close"), IDLE("Relaxed");
        public final String label;
        Intent(String label) { this.label = label; }
    }

    public enum Style { PRESSURE, STANDARD, GUARDED, FINISH }

    /** Counts awareness scans, so tests can check that the work stays bounded. */
    public static final AtomicInteger SCANS = new AtomicInteger();

    private final BotEntity bot;
    private Personality personality;
    public final Awareness aw = new Awareness();
    private Random rnd = new Random();
    private Intent intent = Intent.IDLE;
    private Style style = Style.STANDARD;
    private long intentSince;
    private float lastHealth = -1;
    private final Map<Integer, Long> ignored = new HashMap<>();

    // reaction time
    private LivingEntity reactTo;
    private int reactLeft;
    private int holdTicks;

    // natural behavior
    private Vec3 lookPoint;
    private int lookLeft, glanceLeft, lastLookKind;
    private long nextHop;
    private Vec3 anchor, lastOwnerPos = Vec3.ZERO;
    private BlockPos exploreTarget;
    private long exploreStart, waitUntil, delayUntil;
    private int stillTicks;
    private boolean ownerMoving;

    public Mind(BotEntity bot) {
        this.bot = bot;
    }

    /** The personality comes from the bot record's id, so it stays the same through respawns and restarts. */
    public Personality personality() {
        if (bot.record() != null && !flag("traitsAuto")) {
            var t = bot.record().settings.tag;
            return Personality.build((float) t.getDoubleOr("tBravery", 50) / 100f, (float) t.getDoubleOr("tAggression", 50) / 100f,
                    (float) t.getDoubleOr("tCuriosity", 50) / 100f, (float) t.getDoubleOr("tSociability", 50) / 100f,
                    (float) t.getDoubleOr("tCarefulness", 50) / 100f, (float) t.getDoubleOr("tAlertness", 50) / 100f);
        }
        if (personality == null) {
            java.util.UUID id = bot.record() != null ? bot.record().id : bot.getUUID();
            personality = Personality.of(id);
            rnd = new Random(id.getLeastSignificantBits());
        }
        return personality;
    }

    private boolean flag(String key) {
        return bot.record() == null || bot.record().settings.tag.getBooleanOr(key, true);
    }

    private double num(String key, double def) {
        return bot.record() == null ? def : bot.record().settings.tag.getDoubleOr(key, def);
    }

    private boolean smart() { return flag("mindSmart"); }

    // ---- memory -----------------------------------------------------------------------------

    private BotMemory memory;

    public BotMemory memory() {
        if (memory == null) memory = bot.record().memory();
        return memory;
    }

    // ---- main tick ---------------------------------------------------------------------------

    private ServerPlayer lastOwner;

    public void tick(ServerLevel level, ServerPlayer owner, LivingEntity target, String behavior) {
        lastOwner = owner;
        float h = bot.getHealth();
        if (lastHealth >= 0 && h < lastHealth - 0.01f && bot.hurtTime > 0) onHurt(bot.getLastDamageSource(), lastHealth - h, owner);
        lastHealth = h;

        int bots = BotManager.data(level.getServer()).bots.size();
        int interval = Math.clamp(BotConfig.get().aiInterval + bots / 12, 4, 60);
        if (aw.scannedAt < 0 || (bot.tickCount + bot.getId()) % interval == 0) {
            SCANS.incrementAndGet();
            aw.scan(bot, level, owner, memory(), Math.max(12, Math.min(24, bot.record().settings.num("range"))), flag("learn"));
            decide(level, owner, target, behavior);
        }
        if (target != reactTo) {
            reactTo = target;
            reactLeft = target == null || !smart() ? 0 : reactionTicks();
            holdTicks = 0;
        } else if (reactLeft > 0) reactLeft--;
        if (!ignored.isEmpty() && bot.tickCount % 100 == 0) {
            long now = level.getServer().getTickCount();
            ignored.values().removeIf(t -> t < now);
        }
    }

    private void decide(ServerLevel level, ServerPlayer owner, LivingEntity target, String behavior) {
        if (!smart()) {
            intent = Intent.IDLE;
            style = Style.STANDARD;
            return;
        }
        BotMemory mem = memory();
        float hp = bot.getHealth() / bot.getMaxHealth();
        Personality p = personality();
        float deathFear = flag("learn") && mem.dangerNear(bot.position(), 14, "death") > 0 ? 1.25f : 1f;
        float perceived = aw.ratio * deathFear * (1.35f - 0.7f * p.bravery());

        Style st = Style.STANDARD;
        if (target != null) {
            boolean weak = target.getHealth() <= target.getMaxHealth() * 0.3f;
            if (perceived > 1f || (hp < 0.5f && p.carefulness() > 0.45f)) st = Style.GUARDED;
            else if (weak) st = Style.FINISH;
            else if (p.aggression() > 0.6f && perceived < 0.7f && hp > 0.6f) st = Style.PRESSURE;
        }
        String forced = bot.record().settings.str("fightStyle");
        if (target != null && !forced.isEmpty() && !forced.equals("AUTO")) st = Style.valueOf(forced);
        boolean following = behavior.equals("FOLLOW") || behavior.equals("COME");
        Intent in;
        if (target != null) in = aw.ownerUnderAttack ? Intent.PROTECT : Intent.FIGHT;
        else if (hp < 0.5f && aw.hostiles.isEmpty()) in = Intent.RECOVER;
        else if (following && aw.ownerDist > leash() && aw.hostiles.size() >= 1) in = Intent.REGROUP;
        else if (natural().equals("LIVELY") && behavior.equals("IDLE")) in = Intent.EXPLORE;
        else if (following && aw.ownerDist >= 0 && aw.ownerDist < 12) in = Intent.SOCIAL;
        else in = Intent.IDLE;

        long now = bot.tickCount;
        boolean urgent = in == Intent.FIGHT || in == Intent.PROTECT;
        if ((in != intent || st != style) && (urgent || now - intentSince >= 40)) {
            intent = in;
            style = st;
            intentSince = now;
        }
    }

    // ---- learning ---------------------------------------------------------------------------

    private void onHurt(DamageSource src, float amount, ServerPlayer owner) {
        reactLeft = 0;
        if (src == null || !flag("learn")) return;
        BotMemory mem = memory();
        Entity attacker = src.getEntity();
        if (attacker instanceof LivingEntity le && attacker != bot) {
            mem.foe(Awareness.typeOf(le)).hurt += amount;
            if (le instanceof ServerPlayer sp && !BotManager.isFriendly(bot.record(), sp)) mem.addGrudge(sp.getUUID(), amount);
            mem.dirty = true;
        } else {
            String kind = src.getMsgId();
            if (kind.equals("fall") || kind.equals("lava") || kind.equals("inFire") || kind.equals("onFire") || kind.equals("cactus")
                    || kind.equals("drown") || kind.equals("hotFloor") || kind.equals("sweetBerryBush") || kind.equals("magic"))
                mem.addDanger(bot.blockPosition(), kind, Math.min(3f, amount / 4f + 0.5f));
        }
    }

    public void onKill(LivingEntity victim) {
        if (!flag("learn")) return;
        memory().foe(Awareness.typeOf(victim)).kills++;
        memory().dirty = true;
    }

    public void onDeath() {
        if (!flag("learn")) return;
        BotMemory mem = memory();
        mem.addDanger(bot.blockPosition(), "death", 3f);
        DamageSource src = bot.getLastDamageSource();
        if (src != null && src.getEntity() instanceof LivingEntity le) mem.foe(Awareness.typeOf(le)).losses++;
        mem.dirty = true;
    }

    /** Called whenever the bot found itself stuck. The same spot again and again makes it act sooner next time. */
    public void onStuck() {
        if (!flag("learn")) return;
        memory().addDanger(bot.blockPosition(), "stuck", 1f);
    }

    public boolean stuckBefore() {
        return flag("learn") && memory().dangerNear(bot.position(), 3, "stuck") >= 2;
    }

    // ---- experience -------------------------------------------------------------------------

    public float experience() {
        var r = bot.record();
        return Math.min(1f, (r.kills * 2f + r.aliveTicks / 12000f) / 50f);
    }

    public String experienceLabel() {
        float e = experience();
        return e < 0.15f ? "Rookie" : e < 0.4f ? "Regular" : e < 0.75f ? "Veteran" : "Elite";
    }

    // ---- combat decisions -------------------------------------------------------------------

    public Intent intent() { return intent; }

    public Style style() { return style; }

    public boolean guarded() { return style == Style.GUARDED && smart(); }

    public int reactionTicks() {
        var s = bot.record().settings;
        float base = 4 + (1 - personality().alertness()) * 10;
        String skill = s.str("skill");
        base *= skill.equals("PRO") ? 0.6f : skill.equals("EASY") ? 1.5f : 1f;
        if (s.bool("null") || s.bool("pvpEnemy")) base *= 0.5f;
        base *= 1 - 0.4f * experience();
        base *= (float) (num("reaction", 100) / 100.0);
        if (num("reaction", 100) <= 0) return 0;
        return Math.round(base) + rnd.nextInt(4);
    }

    /** True while the bot is still noticing a new enemy. Real players need a moment too. */
    public boolean reacting() { return reactLeft > 0 && smart(); }

    public double leash() {
        double custom = num("leash", 0);
        return custom > 0 ? custom : 14 + 26 * personality().bravery();
    }

    /** Bots stay near their owner: a bot does not chase a lone mob across the map. */
    public boolean allowChase(LivingEntity target, ServerPlayer owner, boolean ordered, String behavior) {
        var s = bot.record().settings;
        if (!smart() || !flag("chaseLeash") || ordered || owner == null || owner.level() != bot.level() || s.bool("pvpEnemy") || s.bool("null") || target == owner) return true;
        if (!behavior.equals("FOLLOW") && !behavior.equals("COME")) return true;
        double leash = leash() * (style == Style.PRESSURE ? 1.3 : style == Style.GUARDED ? 0.6 : 1);
        return target.distanceTo(owner) <= leash;
    }

    public void ignore(LivingEntity e, int ticks) {
        ignored.put(e.getId(), bot.level().getServer().getTickCount() + (long) ticks);
    }

    public boolean ignored(LivingEntity e) {
        Long t = ignored.get(e.getId());
        return t != null && t > bot.level().getServer().getTickCount();
    }

    /** Swaps to a more urgent enemy: a creeper about to blow, an archer shooting, something already biting. */
    public LivingEntity prioritize(LivingEntity current) {
        if (aw.hostiles.isEmpty() || !smart() || !flag("prioritize")) return current;
        double cur = current == null ? 99 : bot.distanceTo(current);
        LivingEntity best = current;
        float bestScore = current == null ? -1 : urgency(current, cur);
        for (LivingEntity e : aw.hostiles) {
            if (e == current || !e.isAlive() || ignored(e) || !BotTargeting.valid(bot, e)) continue;
            double d = bot.distanceTo(e);
            if (d > bot.record().settings.num("range")) continue;
            float u = urgency(e, d);
            if (u > bestScore + 1.5f) {
                bestScore = u;
                best = e;
            }
        }
        return best;
    }

    private float urgency(LivingEntity e, double d) {
        String type = Awareness.typeOf(e);
        float u = Awareness.baseThreat(type, d) * memory().threatFactor(type);
        u += (float) Math.max(0, 8 - d) * 0.4f;
        // Teamwork: help with whatever the owner is fighting, and go after whatever hurt the owner.
        if (lastOwner != null && flag("assistOwner")) {
            if (e == lastOwner.getLastHurtMob() && lastOwner.tickCount - lastOwner.getLastHurtMobTimestamp() < 100) u += 3f;
            if (e == lastOwner.getLastHurtByMob() && lastOwner.tickCount - lastOwner.getLastHurtByMobTimestamp() < 100) u += 4f;
        }
        if (d < 2.5) u += 2.5f;
        if (e.getHealth() < e.getMaxHealth() * 0.3f && d < 6) u += 1f;
        return u;
    }

    /** With several enemies around, a careful bot lets them come to it, next to its owner, instead of running out alone. */
    public boolean holdGround(double dist, boolean ranged, ServerPlayer owner) {
        if (!smart() || !flag("holdGround") || style != Style.GUARDED || ranged || aw.rangedThreat || owner == null || dist < 5 || aw.ownerDist < 0 || aw.ownerDist > 12) return false;
        if (++holdTicks > 100) return false;
        return true;
    }

    // ---- natural behavior ------------------------------------------------------------------

    public String natural() {
        String n = bot.record().settings.str("natural");
        return n.isEmpty() ? "CALM" : n;
    }

    /** Eating threshold: careful bots top up their health earlier when nothing is around. */
    public float eatThreshold() {
        double custom = num("eatAt", 0);
        if (custom > 0) return (float) (custom / 100.0);
        return aw.hostiles.isEmpty() && smart() ? 0.6f + 0.15f * personality().carefulness() : 0.6f;
    }

    public boolean edgeCrouch(boolean standingStill) {
        return standingStill && flag("edgeCrouch") && !natural().equals("OFF") && aw.nearEdge && !bot.isInWater();
    }

    /** Follow distance that breathes a little over time, so followers do not stand at a fixed ring. */
    public double keepJitter(double keep) {
        if (natural().equals("OFF") || !flag("followJitter")) return keep;
        double phase = Math.sin((bot.tickCount + bot.getId() * 37L) / 240.0);
        return keep * (1 + (0.12 + 0.1 * (1 - personality().sociability())) * phase);
    }

    /** A moment of reaction before a bot that has been standing around sets off after its owner. */
    public boolean waitingToReact(ServerPlayer owner) {
        if (natural().equals("OFF") || !flag("reactToMove")) return false;
        boolean moving = owner.position().distanceToSqr(lastOwnerPos) > 0.0025;
        lastOwnerPos = owner.position();
        if (moving) {
            if (!ownerMoving && stillTicks > 40) delayUntil = bot.tickCount + 3 + Math.round((1 - personality().alertness()) * 8) + rnd.nextInt(4);
            ownerMoving = true;
            stillTicks = 0;
        } else {
            ownerMoving = false;
            stillTicks++;
        }
        return bot.tickCount < delayUntil;
    }

    /** Looks around like a player: at its owner, at nearby creatures, at danger, or just somewhere. Also small idle fidgets. */
    public void natural(ServerPlayer owner, boolean moving) {
        if (natural().equals("OFF") || bot.isSleeping() || bot.isPassenger()) return;
        if (flag("lookAround") && --lookLeft <= 0) pickLook(owner, moving);
        if (flag("lookAround") && lookPoint != null && (!moving || glanceLeft-- > 0)) bot.getLookControl().setLookAt(lookPoint.x, lookPoint.y, lookPoint.z, 14f, 28f);
        if (!moving && natural().equals("LIVELY") && flag("idleHops") && bot.onGround()) {
            long t = bot.tickCount;
            if (t >= nextHop) {
                nextHop = t + 200 + rnd.nextInt(500);
                if (personality().curiosity() > 0.4f) bot.getJumpControl().jump();
            }
            if (rnd.nextInt(500) == 0) bot.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        }
    }

    private void pickLook(ServerPlayer owner, boolean moving) {
        Personality p = personality();
        Vec3 eye = bot.getEyePosition();
        lookPoint = null;
        float roll = rnd.nextFloat();
        int kind = 0; // 0 = a random glance, 1 = danger, 2 = owner, 3 = something interesting
        if (aw.nearest != null && aw.nearestDist < 24 && roll < 0.3f + p.alertness() * 0.5f) kind = 1;
        else if (owner != null && owner.level() == bot.level() && bot.distanceToSqr(owner) < 256 && roll < 0.45f + p.sociability() * 0.4f) kind = 2;
        else if (!aw.interesting.isEmpty() && roll < 0.5f + p.curiosity() * 0.4f) kind = 3;
        // People do not stare at the same thing twice in a row: alternate with a look somewhere else.
        if (kind != 0 && kind == lastLookKind && kind != 1) kind = 0;
        lastLookKind = kind;
        switch (kind) {
            case 1 -> lookPoint = aw.nearest.getEyePosition();
            case 2 -> lookPoint = owner.getEyePosition();
            case 3 -> lookPoint = aw.interesting.get(rnd.nextInt(aw.interesting.size())).getEyePosition();
            default -> { }
        }
        if (lookPoint == null) {
            double yaw = Math.toRadians(bot.getYRot() + (rnd.nextDouble() - 0.5) * 150);
            double pitch = Math.toRadians(-10 + rnd.nextDouble() * 25);
            lookPoint = eye.add(-Math.sin(yaw) * Math.cos(pitch) * 8, -Math.sin(pitch) * 8, Math.cos(yaw) * Math.cos(pitch) * 8);
        }
        if (moving) {
            glanceLeft = rnd.nextFloat() < 0.35f ? 14 : 0;
            lookLeft = 30 + rnd.nextInt(60);
        } else {
            glanceLeft = 0;
            lookLeft = 20 + rnd.nextInt(50) + Math.round((1 - p.alertness()) * 30);
        }
    }

    // ---- exploring ----------------------------------------------------------------------------

    public void resetExplore() {
        exploreTarget = null;
        anchor = null;
        waitUntil = 0;
    }

    /** Where an idle, lively bot wants to wander, or null while it is resting. It prefers places it has not seen and avoids places that hurt it. */
    public Vec3 exploreGoal(ServerLevel level, String behavior) {
        if (!natural().equals("LIVELY") || !behavior.equals("IDLE") || bot.isPassenger() || bot.isInWater()) {
            exploreTarget = null;
            return null;
        }
        long now = bot.tickCount;
        if (anchor == null) anchor = bot.position();
        if (waitUntil > now) return null;
        BotMemory mem = memory();
        if (exploreTarget == null) {
            exploreTarget = chooseSpot(level, mem);
            if (exploreTarget == null) {
                waitUntil = now + 100;
                return null;
            }
            exploreStart = now;
        }
        Vec3 c = Vec3.atBottomCenterOf(exploreTarget);
        if (bot.position().distanceToSqr(c) < 2.5 || now - exploreStart > 240) {
            mem.markVisited(exploreTarget);
            exploreTarget = null;
            waitUntil = now + 50 + rnd.nextInt(120);
            bot.getNavigation().stop();
            return null;
        }
        return c;
    }

    private BlockPos chooseSpot(ServerLevel level, BotMemory mem) {
        double custom = num("wanderRadius", 0);
        double radius = custom > 0 ? Math.max(5, custom) : 10 + 8 * personality().curiosity();
        BlockPos best = null;
        float bestScore = -99;
        for (int i = 0; i < 6; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2, r = 4 + rnd.nextDouble() * (radius - 4);
            int x = (int) Math.floor(anchor.x + Math.cos(ang) * r), z = (int) Math.floor(anchor.z + Math.sin(ang) * r);
            BlockPos spot = standAt(level, x, z, bot.blockPosition().getY());
            if (spot == null) continue;
            float danger = mem.dangerNear(Vec3.atBottomCenterOf(spot), 6);
            if (danger >= 2) continue;
            float score = rnd.nextFloat() * 0.5f + (mem.wasVisited(spot) ? 0 : 2) - danger + (float) (r / radius) * personality().curiosity();
            if (score > bestScore) {
                var path = bot.getNavigation().createPath(spot, 1);
                if (path == null || !path.canReach()) continue;
                bestScore = score;
                best = spot;
            }
        }
        return best;
    }

    private static BlockPos standAt(ServerLevel level, int x, int z, int y0) {
        for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            BlockPos p = new BlockPos(x, y0 + dy, z);
            if (level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) continue;
            if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty() || !level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()) continue;
            if (!level.getFluidState(p).isEmpty() || !level.getFluidState(p.below()).isEmpty()) continue;
            return p;
        }
        return null;
    }

    // ---- display -----------------------------------------------------------------------------

    public String summary() {
        return personality().archetype() + " (" + personality().describe() + ")";
    }
}

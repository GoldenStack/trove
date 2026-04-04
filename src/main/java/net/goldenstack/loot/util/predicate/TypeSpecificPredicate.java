package net.goldenstack.loot.util.predicate;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import net.kyori.adventure.key.Key;
import net.minestom.server.MinecraftServer;
import net.minestom.server.codec.Codec;
import net.minestom.server.codec.StructCodec;
import net.minestom.server.entity.Entity;
import net.minestom.server.entity.EntityType;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;
import net.minestom.server.entity.metadata.animal.SheepMeta;
import net.minestom.server.entity.metadata.other.SlimeMeta;
import net.minestom.server.instance.block.predicate.DataComponentPredicates;
import net.minestom.server.registry.DynamicRegistry;
import net.minestom.server.registry.Registry;
import net.minestom.server.statistic.PlayerStatistic;
import net.minestom.server.statistic.StatisticCategory;
import net.minestom.server.statistic.StatisticType;
import net.minestom.server.utils.Either;
import net.minestom.server.utils.Range;

// TODO: fishing_hook, lightning, looking_at in player, advancements in player, recipes in player, raider

@SuppressWarnings("UnstableApiUsage")
public sealed interface TypeSpecificPredicate permits
            TypeSpecificPredicate.FishingHookPredicate,
            TypeSpecificPredicate.LightningPredicate,
            TypeSpecificPredicate.PlayerPredicate,
            TypeSpecificPredicate.RaiderPredicate,
            TypeSpecificPredicate.SheepPredicate,
            TypeSpecificPredicate.SlimePredicate {

    public static final Registry<StructCodec<? extends TypeSpecificPredicate>> REGISTRY = DynamicRegistry.fromMap(
            Key.key("type"),
            Map.entry(Key.key("fishing_hook"), FishingHookPredicate.CODEC),
            Map.entry(Key.key("lightning"), LightningPredicate.CODEC),
            Map.entry(Key.key("player"), PlayerPredicate.CODEC),
            Map.entry(Key.key("raider"), RaiderPredicate.CODEC),
            Map.entry(Key.key("sheep"), SheepPredicate.CODEC),
            Map.entry(Key.key("slime"), SlimePredicate.CODEC));
    public static final StructCodec<TypeSpecificPredicate> CODEC = Codec.RegistryTaggedUnion(REGISTRY, TypeSpecificPredicate::codec);

    boolean test(@NotNull Entity entity);
    StructCodec<? extends TypeSpecificPredicate> codec();


    public static record FishingHookPredicate(@Nullable Boolean inOpenWater) implements TypeSpecificPredicate {
        public static final @NotNull StructCodec<FishingHookPredicate> CODEC = StructCodec.struct(
            "in_open_water", Codec.BOOLEAN.optional(), FishingHookPredicate::inOpenWater,
            FishingHookPredicate::new
        );

        @Override public boolean test(@NotNull Entity entity) {
            if (!entity.getEntityType().equals(EntityType.FISHING_BOBBER)) return false;
            return inOpenWater == null; // TODO
        }

		@Override
		public StructCodec<? extends TypeSpecificPredicate> codec() {
		    return CODEC;
		}
    }

    public record LightningPredicate(@Nullable Range.Int blocksSetOnFire, @Nullable EntityPredicate entityStruck) implements TypeSpecificPredicate {
        public static final @NotNull StructCodec<LightningPredicate> CODEC = StructCodec.struct(
            "blocks_set_on_fire", DataComponentPredicates.INT_RANGE_CODEC.optional(), LightningPredicate::blocksSetOnFire,
            "entity_struck", EntityPredicate.CODEC.optional(), LightningPredicate::entityStruck,
            LightningPredicate::new
        );

        @Override public boolean test(@NotNull Entity entity) {
            if (!entity.getEntityType().equals(EntityType.LIGHTNING_BOLT)) return false;
            return blocksSetOnFire == null && entityStruck == null; // TODO
        }

		@Override
		public StructCodec<? extends TypeSpecificPredicate> codec() {
		    return CODEC;
		}
    }

    public record PlayerPredicate(
        @Nullable EntityPredicate lookingAt,
        @NotNull Map<Key, Either<Boolean, Map<Key, Boolean>>> advancements,
        @Nullable Set<GameMode> gamemode,
        @Nullable Range.Int level,
        @NotNull Map<Key, Boolean> recipes,
        @NotNull List<Statistic> stats,
        @Nullable InputPredicate input,
        @Nullable FoodPredicate food
    ) implements TypeSpecificPredicate {
        public static final @NotNull StructCodec<PlayerPredicate> CODEC = StructCodec.struct(
            "looking_at", EntityPredicate.CODEC.optional(), PlayerPredicate::lookingAt,
            "advancements", Codec.KEY.mapValue(Codec.Either(Codec.BOOLEAN, Codec.KEY.mapValue(Codec.BOOLEAN))).optional(Map.of()), PlayerPredicate::advancements,
            "gamemode", Codec.Enum(GameMode.class).set().optional(), PlayerPredicate::gamemode,
            "level", DataComponentPredicates.INT_RANGE_CODEC.optional(), PlayerPredicate::level,
            "recipes", Codec.KEY.mapValue(Codec.BOOLEAN).optional(Map.of()), PlayerPredicate::recipes,
            "stats", Statistic.CODEC.list().optional(List.of()), PlayerPredicate::stats,
            "input", InputPredicate.CODEC.optional(), PlayerPredicate::input,
            "food", FoodPredicate.CODEC.optional(), PlayerPredicate::food,
            PlayerPredicate::new
        );

        @Override public boolean test(@NotNull Entity entity) {
            if (!(entity instanceof Player player)) return false;
            if (!advancements.isEmpty()) return false; // TODO
            if (gamemode != null && !gamemode.contains(player.getGameMode())) return false;
            if (level != null && !level.inRange(player.getLevel())) return false;
            if (!recipes.isEmpty()) return false; // TODO
            for (final var stat : stats) {
                if (!stat.test(player)) return false;
            }

            if (input != null && !input.test(player)) return false;
            if (food != null && !food.test(player)) return false;
            return true;
        }

		@Override
		public StructCodec<? extends TypeSpecificPredicate> codec() {
		    return CODEC;
		}

        public record Statistic(@NotNull StatisticCategory type, @NotNull Key stat, @NotNull Range.Int value) {
            public static final @NotNull StructCodec<Statistic> CODEC = StructCodec.struct(
                "type", Codec.Enum(StatisticCategory.class), Statistic::type,
                "stat", Codec.KEY, Statistic::stat,
                "value", DataComponentPredicates.INT_RANGE_CODEC, Statistic::value,
                Statistic::new
            );

            public PlayerStatistic getPlayerStatistic() {
                final var registries = MinecraftServer.process();
                var id = 0;
                if (type == StatisticCategory.MINED)
                    id = registries.blocks().getId(registries.blocks().getKey(stat));
                else if (type == StatisticCategory.CRAFTED)
                    id = registries.material().getId(registries.material().getKey(stat));
                else if (type == StatisticCategory.USED)
                    id = registries.material().getId(registries.material().getKey(stat));
                else if (type == StatisticCategory.BROKEN)
                    id = registries.material().getId(registries.material().getKey(stat));
                else if (type == StatisticCategory.PICKED_UP)
                    id = registries.material().getId(registries.material().getKey(stat));
                else if (type == StatisticCategory.DROPPED)
                    id = registries.material().getId(registries.material().getKey(stat));
                else if (type == StatisticCategory.KILLED)
                    id = registries.entityType().getId(registries.entityType().getKey(stat));
                else if (type == StatisticCategory.KILLED_BY)
                    id = registries.entityType().getId(registries.entityType().getKey(stat));
                else if (type == StatisticCategory.CUSTOM)
                    id = StatisticType.fromKey(stat).id();
                else throw new RuntimeException("Unknown statistic category: " + type);
                return new PlayerStatistic(type, id);
            }

            public boolean test(@NotNull Player player) {
                final var statValue = player.getStatisticValueMap().getOrDefault(getPlayerStatistic(), 0);
                return value.inRange(statValue);
            }
        }

        public record InputPredicate(
            @Nullable Boolean forward, @Nullable Boolean backward,
            @Nullable Boolean left, @Nullable Boolean right,
            @Nullable Boolean jump, @Nullable Boolean sneak, @Nullable Boolean sprint
        ) {
            public static final @NotNull StructCodec<InputPredicate> CODEC = StructCodec.struct(
                "forward", Codec.BOOLEAN.optional(), InputPredicate::forward,
                "backward", Codec.BOOLEAN.optional(), InputPredicate::backward,
                "left", Codec.BOOLEAN.optional(), InputPredicate::left,
                "right", Codec.BOOLEAN.optional(), InputPredicate::right,
                "jump", Codec.BOOLEAN.optional(), InputPredicate::jump,
                "sneak", Codec.BOOLEAN.optional(), InputPredicate::sneak,
                "sprint", Codec.BOOLEAN.optional(), InputPredicate::sprint,
                InputPredicate::new
            );

            public boolean test(@NotNull Player player) {
                final var inputs = player.inputs();
                if (forward != null && inputs.forward() != forward) return false;
                if (backward != null && inputs.backward() != backward) return false;
                if (left != null && inputs.left() != left) return false;
                if (right != null && inputs.right() != right) return false;
                if (jump != null && inputs.jump() != jump) return false;
                if (sneak != null && inputs.shift() != sneak) return false;
                if (sprint != null && inputs.sprint() != sprint) return false;
                return true;
            }
        }

        public record FoodPredicate(@Nullable Range.Int level, @Nullable Range.Double saturation) {
            public static final @NotNull StructCodec<FoodPredicate> CODEC = StructCodec.struct(
                "level", DataComponentPredicates.INT_RANGE_CODEC.optional(), FoodPredicate::level,
                "saturation", DataComponentPredicates.DOUBLE_RANGE_CODEC.optional(), FoodPredicate::saturation,
                FoodPredicate::new
            );

            public boolean test(@NotNull Player player) {
                if (level != null && !level.inRange(player.getFood())) return false;
                if (saturation != null && !saturation.inRange(player.getFoodSaturation())) return false;
                return true;
            }
        }
    }

    public record RaiderPredicate(@Nullable Boolean isCaptain, @Nullable Boolean hasRaid) implements TypeSpecificPredicate {
        public static final @NotNull StructCodec<RaiderPredicate> CODEC = StructCodec.struct(
            "is_captain", Codec.BOOLEAN.optional(), RaiderPredicate::isCaptain,
            "has_raid", Codec.BOOLEAN.optional(), RaiderPredicate::hasRaid,
            RaiderPredicate::new
        );

        @Override public boolean test(@NotNull Entity entity) {
            return isCaptain == null && hasRaid == null; // TODO
        }

		@Override
		public StructCodec<? extends TypeSpecificPredicate> codec() {
		    return CODEC;
		}
    }

    public record SheepPredicate(@Nullable Boolean sheared) implements TypeSpecificPredicate {
        public static final @NotNull StructCodec<SheepPredicate> CODEC = StructCodec.struct(
            "sheared", Codec.BOOLEAN.optional(), SheepPredicate::sheared,
            SheepPredicate::new
        );
        
        @Override public boolean test(@NotNull Entity entity) {
            if (!entity.getEntityType().equals(EntityType.SHEEP)) return false;
            if (!(entity.getEntityMeta() instanceof SheepMeta meta)) return false;
            if (sheared != null && meta.isSheared() != sheared) return false;
            return true;
        }

		@Override
		public StructCodec<? extends TypeSpecificPredicate> codec() {
		    return CODEC;
		}
    }

    public record SlimePredicate(@Nullable Range.Int size) implements TypeSpecificPredicate {
        public static final @NotNull StructCodec<SlimePredicate> CODEC = StructCodec.struct(
            "size", DataComponentPredicates.INT_RANGE_CODEC.optional(), SlimePredicate::size,
            SlimePredicate::new
        );
        @Override public boolean test(@NotNull Entity entity) {
            if (!entity.getEntityType().equals(EntityType.SLIME) && !entity.getEntityType().equals(EntityType.MAGMA_CUBE)) return false;
            if (!(entity.getEntityMeta() instanceof SlimeMeta meta)) return false;
            return size == null || size.inRange(meta.getSize());
        }

		@Override
		public StructCodec<? extends TypeSpecificPredicate> codec() {
		    return CODEC;
		}
    }
}


package net.talklounge.advancedlogs;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.math.vector.Vector3d;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.windows.BlockWindow;
import com.hypixel.hytale.server.core.entity.entities.player.windows.ItemContainerWindow;
import com.hypixel.hytale.server.core.entity.entities.player.windows.Window;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.inventory.InventoryChangeEvent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.ListTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveType;
import com.hypixel.hytale.server.core.inventory.transaction.Transaction;
import com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatValue;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.entities.NPCEntity;

public class AdvancedLogs extends JavaPlugin {

    public AdvancedLogs(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        getEntityStoreRegistry().registerSystem(new BreakBlockLogSystem(this));
        getEntityStoreRegistry().registerSystem(new PlaceBlockLogSystem(this));
        getEntityStoreRegistry().registerSystem(new DamageLogSystem(this));
        getEntityStoreRegistry().registerSystem(new InventoryChangeLogSystem(this));
    }

    private void logBlock(Player player, String action, BlockType blockType, Vector3i position) {
        getLogger().atInfo().log("%s %s %s at %s".formatted(
                player.getDisplayName(),
                action,
                blockType.getId(),
                format(position)
        ));
    }

    private void logDamage(Player player, String targetName, Ref<EntityStore> targetRef, Store<EntityStore> store, Damage damage) {
        Vector3d position = entityPosition(targetRef, store);
        float after = health(targetRef, store);
        float before = after + damage.getAmount();

        if (after <= 0.0F) {
            getLogger().atInfo().log("%s killed %s at %s".formatted(
                    player.getDisplayName(),
                    targetName,
                    format(position)
            ));
            return;
        }

        getLogger().atInfo().log("%s punched %s (HP: %.1f -> %.1f) at %s".formatted(
                player.getDisplayName(),
                targetName,
                before,
                after,
                format(position)
        ));
    }

    private void logInventory(Player player, Transaction transaction) {
        if (transaction == null || !transaction.succeeded()) {
            return;
        }

        logTransaction(player, transaction);
    }

    private void logTransaction(Player player, Transaction transaction) {
        if (transaction instanceof MoveTransaction<?> moveTransaction) {
            logMoveTransaction(player, moveTransaction);
            return;
        }

        if (transaction instanceof ListTransaction<?> listTransaction) {
            for (Transaction nestedTransaction : listTransaction.getList()) {
                logTransaction(player, nestedTransaction);
            }
        }
    }

    private void logMoveTransaction(Player player, MoveTransaction<?> transaction) {
        BlockWindow window = getOpenBlockItemContainerWindow(player, transaction.getOtherContainer());
        if (window == null) {
            return;
        }

        if (transaction.getMoveType() == MoveType.MOVE_FROM_SELF) {
            logItem(player, "put", transaction.getRemoveTransaction().getOutput(), window);
            return;
        }

        if (transaction.getMoveType() == MoveType.MOVE_TO_SELF) {
            logItem(player, "took", transaction.getRemoveTransaction().getOutput(), window);
        }
    }

    private void logItem(Player player, String action, ItemStack itemStack, BlockWindow window) {
        if (ItemStack.isEmpty(itemStack)) {
            return;
        }

        getLogger().atInfo().log("%s %s %s x%d from %s at %d,%d,%d".formatted(
                player.getDisplayName(),
                action,
                itemStack.getItemId(),
                itemStack.getQuantity(),
                window.getBlockType().getId(),
                window.getX(),
                window.getY(),
                window.getZ()
        ));
    }

    private static BlockWindow getOpenBlockItemContainerWindow(Player player, ItemContainer container) {
        for (Window window : player.getWindowManager().getWindows()) {
            if (!(window instanceof BlockWindow blockWindow)
                    || !(window instanceof ItemContainerWindow itemContainerWindow)) {
                continue;
            }

            ItemContainer windowContainer = itemContainerWindow.getItemContainer();
            if (windowContainer == container
                    || windowContainer.containsContainer(container)
                    || container.containsContainer(windowContainer)) {
                return blockWindow;
            }
        }

        return null;
    }

    private static Player sourcePlayer(Damage damage, Store<EntityStore> store) {
        Damage.Source source = damage.getSource();
        if (!(source instanceof Damage.EntitySource entitySource)) {
            return null;
        }

        return store.getComponent(entitySource.getRef(), Player.getComponentType());
    }

    private static String targetName(Ref<EntityStore> ref, Store<EntityStore> store) {
        DisplayNameComponent displayName = store.getComponent(ref, DisplayNameComponent.getComponentType());
        if (displayName != null) {
            String name = rawText(displayName.getDisplayName());
            if (name != null) {
                return name;
            }
        }

        NPCEntity npcEntity = store.getComponent(ref, NPCEntity.getComponentType());
        if (npcEntity != null && npcEntity.getNPCTypeId() != null && !npcEntity.getNPCTypeId().isBlank()) {
            return npcEntity.getNPCTypeId();
        }

        return "Entity";
    }

    private static String rawText(Message message) {
        if (message == null || message.getRawText() == null || message.getRawText().isBlank()) {
            return null;
        }

        return message.getRawText();
    }

    private static Vector3d entityPosition(Ref<EntityStore> ref, Store<EntityStore> store) {
        TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
        if (transform == null) {
            return Vector3d.ZERO;
        }

        return transform.getPosition();
    }

    private static float health(Ref<EntityStore> ref, Store<EntityStore> store) {
        EntityStatMap stats = store.getComponent(ref, EntityStatMap.getComponentType());
        if (stats == null) {
            return 0.0F;
        }

        EntityStatValue health = stats.get(DefaultEntityStatTypes.getHealth());
        if (health == null) {
            return 0.0F;
        }

        return health.get();
    }

    private static String format(Vector3i position) {
        return "%d,%d,%d".formatted(position.getX(), position.getY(), position.getZ());
    }

    private static String format(Vector3d position) {
        return "%d,%d,%d".formatted(
                (int) Math.floor(position.getX()),
                (int) Math.floor(position.getY()),
                (int) Math.floor(position.getZ())
        );
    }

    private static class BreakBlockLogSystem extends EntityEventSystem<EntityStore, BreakBlockEvent> {
        private final AdvancedLogs plugin;

        private BreakBlockLogSystem(AdvancedLogs plugin) {
            super(BreakBlockEvent.class);
            this.plugin = plugin;
        }

        @Override
        public Query<EntityStore> getQuery() {
            return Player.getComponentType();
        }

        @Override
        public void handle(int index, ArchetypeChunk<EntityStore> archetypeChunk, Store<EntityStore> store,
                           CommandBuffer<EntityStore> commandBuffer, BreakBlockEvent event) {
            Player player = archetypeChunk.getComponent(index, Player.getComponentType());
            plugin.logBlock(player, "digged", event.getBlockType(), event.getTargetBlock());
        }
    }

    private static class PlaceBlockLogSystem extends EntityEventSystem<EntityStore, PlaceBlockEvent> {
        private final AdvancedLogs plugin;

        private PlaceBlockLogSystem(AdvancedLogs plugin) {
            super(PlaceBlockEvent.class);
            this.plugin = plugin;
        }

        @Override
        public Query<EntityStore> getQuery() {
            return Player.getComponentType();
        }

        @Override
        public void handle(int index, ArchetypeChunk<EntityStore> archetypeChunk, Store<EntityStore> store,
                           CommandBuffer<EntityStore> commandBuffer, PlaceBlockEvent event) {
            Player player = archetypeChunk.getComponent(index, Player.getComponentType());
            ItemStack itemInHand = event.getItemInHand();
            String blockId = ItemStack.isEmpty(itemInHand) || itemInHand.getBlockKey() == null
                    ? "unknown_block"
                    : itemInHand.getBlockKey();
            plugin.getLogger().atInfo().log("%s placed %s at %s".formatted(
                    player.getDisplayName(),
                    blockId,
                    format(event.getTargetBlock())
            ));
        }
    }

    private static class DamageLogSystem extends EntityEventSystem<EntityStore, Damage> {
        private final AdvancedLogs plugin;

        private DamageLogSystem(AdvancedLogs plugin) {
            super(Damage.class);
            this.plugin = plugin;
        }

        @Override
        public Query<EntityStore> getQuery() {
            return Query.any();
        }

        @Override
        public void handle(int index, ArchetypeChunk<EntityStore> archetypeChunk, Store<EntityStore> store,
                           CommandBuffer<EntityStore> commandBuffer, Damage event) {
            Player player = sourcePlayer(event, store);
            if (player == null || event.getAmount() <= 0.0F) {
                return;
            }

            Ref<EntityStore> targetRef = archetypeChunk.getReferenceTo(index);
            if (store.getComponent(targetRef, Player.getComponentType()) != null) {
                return;
            }

            plugin.logDamage(player, targetName(targetRef, store), targetRef, store, event);
        }
    }

    private static class InventoryChangeLogSystem extends EntityEventSystem<EntityStore, InventoryChangeEvent> {
        private final AdvancedLogs plugin;

        private InventoryChangeLogSystem(AdvancedLogs plugin) {
            super(InventoryChangeEvent.class);
            this.plugin = plugin;
        }

        @Override
        public Query<EntityStore> getQuery() {
            return Player.getComponentType();
        }

        @Override
        public void handle(int index, ArchetypeChunk<EntityStore> archetypeChunk, Store<EntityStore> store,
                           CommandBuffer<EntityStore> commandBuffer, InventoryChangeEvent event) {
            Player player = archetypeChunk.getComponent(index, Player.getComponentType());
            plugin.logInventory(player, event.getTransaction());
        }
    }
}

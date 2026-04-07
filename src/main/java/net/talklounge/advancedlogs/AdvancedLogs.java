package net.talklounge.advancedlogs;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.math.vector.Vector3i;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent;
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent;
import com.hypixel.hytale.server.core.inventory.InventoryChangeEvent;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackSlotTransaction;
import com.hypixel.hytale.server.core.modules.entity.component.DisplayNameComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap;
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.logging.Level;
import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public final class AdvancedLogs extends JavaPlugin {
    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    private static final java.util.Map<String, Vector3i> lastContainerUse = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Map<String, String> lastContainerBlock = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.Set<String> recentLogs = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private static final long LOG_COOLDOWN_MS = 500;
    private static long lastCleanup = 0;

    public AdvancedLogs(@Nonnull JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        this.getEntityStoreRegistry().registerSystem(new BreakBlockLogSystem());
        this.getEntityStoreRegistry().registerSystem(new PlaceBlockLogSystem());
        this.getEntityStoreRegistry().registerSystem(new UseBlockLogSystem());
        this.getEntityStoreRegistry().registerSystem(new DamageLogSystem());
        this.getEntityStoreRegistry().registerSystem(new InventoryChangeLogSystem());
        LOGGER.at(Level.INFO).log("AdvancedLogs enabled");
    }

    private static class BreakBlockLogSystem extends EntityEventSystem<EntityStore, BreakBlockEvent> {
        BreakBlockLogSystem() {
            super(BreakBlockEvent.class);
        }

        @Override
        public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull BreakBlockEvent event) {
            Ref<EntityStore> ref = chunk.getReferenceTo(index);
            String playerName = getPlayerName(store, ref);
            if (playerName != null) {
                Vector3i pos = event.getTargetBlock();
                String blockName = event.getBlockType().getId();
                LOGGER.at(Level.INFO).log("%s digged %s at %d,%d,%d", playerName, blockName, pos.getX(), pos.getY(), pos.getZ());
            }
        }

        @Nullable
        @Override
        public com.hypixel.hytale.component.query.Query<EntityStore> getQuery() {
            return Archetype.empty();
        }
    }

    private static class PlaceBlockLogSystem extends EntityEventSystem<EntityStore, PlaceBlockEvent> {
        PlaceBlockLogSystem() {
            super(PlaceBlockEvent.class);
        }

        @Override
        public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull PlaceBlockEvent event) {
            Ref<EntityStore> ref = chunk.getReferenceTo(index);
            String playerName = getPlayerName(store, ref);
            if (playerName != null) {
                Vector3i pos = event.getTargetBlock();
                String blockName = event.getItemInHand() != null ? event.getItemInHand().getItem().getId() : "unknown";
                LOGGER.at(Level.INFO).log("%s placed %s at %d,%d,%d", playerName, blockName, pos.getX(), pos.getY(), pos.getZ());
            }
        }

        @Nullable
        @Override
        public com.hypixel.hytale.component.query.Query<EntityStore> getQuery() {
            return Archetype.empty();
        }
    }

    private static class UseBlockLogSystem extends EntityEventSystem<EntityStore, UseBlockEvent.Post> {
        UseBlockLogSystem() {
            super(UseBlockEvent.Post.class);
        }

        @Override
        public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull UseBlockEvent.Post event) {
            Ref<EntityStore> ref = chunk.getReferenceTo(index);
            String playerName = getPlayerName(store, ref);
            if (playerName == null) return;

            Vector3i pos = event.getTargetBlock();
            com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType blockType = event.getBlockType();
            String blockName = blockType.getGroup();
            if (blockName == null || blockName.isEmpty()) {
                blockName = blockType.getId();
            }
            
            String playerKey = playerName;
            lastContainerUse.put(playerKey, new Vector3i(pos.getX(), pos.getY(), pos.getZ()));
            lastContainerBlock.put(playerKey, blockName);
        }

        @Nullable
        @Override
        public com.hypixel.hytale.component.query.Query<EntityStore> getQuery() {
            return Archetype.empty();
        }
    }

    private static class DamageLogSystem extends EntityEventSystem<EntityStore, Damage> {
        DamageLogSystem() {
            super(Damage.class);
        }

        @Override
        public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull Damage event) {
            if (event.getSource() instanceof Damage.EntitySource entitySource) {
                Ref<EntityStore> attackerRef = entitySource.getRef();
                if (attackerRef != null && attackerRef.isValid()) {
                    String attackerName = getPlayerName(store, attackerRef);
                    if (attackerName != null) {
                        Ref<EntityStore> victimRef = chunk.getReferenceTo(index);
                        
                        String mobName = "unknown";
                        
                        try {
                            DisplayNameComponent displayName = store.getComponent(victimRef, DisplayNameComponent.getComponentType());
                            if (displayName != null && displayName.getDisplayName() != null) {
                                Message msg = displayName.getDisplayName();
                                if (msg != null) {
                                    String rawText = msg.getRawText();
                                    if (rawText != null) mobName = rawText;
                                }
                            }
                            
                            if ("unknown".equals(mobName)) {
                                try {
                                    var npcEntity = store.getComponent(victimRef, com.hypixel.hytale.server.npc.entities.NPCEntity.getComponentType());
                                    if (npcEntity != null) {
                                        String typeId = npcEntity.getNPCTypeId();
                                        if (typeId != null) mobName = typeId;
                                    }
                                } catch (Exception ignored) {}
                            }
                            
                            if ("unknown".equals(mobName)) {
                                String className = store.getClass().getSimpleName();
                                if (className != null) mobName = className;
                            }
                        } catch (Exception e) {
                            mobName = "unknown";
                        }
                        
                        float healthBefore = 0f;
                        float healthAfter = 0f;
                        float damageAmount = event.getAmount();
                        
                        var statMap = store.getComponent(victimRef, EntityStatMap.getComponentType());
                        if (statMap != null) {
                            int healthIndex = DefaultEntityStatTypes.getHealth();
                            var healthStat = statMap.get(healthIndex);
                            if (healthStat != null) {
                                healthAfter = healthStat.get();
                                healthBefore = healthAfter + damageAmount;
                            }
                        }
                        
                        boolean killed = healthAfter <= 0f;
                        
                        TransformComponent transform = store.getComponent(victimRef, TransformComponent.getComponentType());
                        int x = 0, y = 0, z = 0;
                        if (transform != null) {
                            x = (int) transform.getPosition().x;
                            y = (int) transform.getPosition().y;
                            z = (int) transform.getPosition().z;
                        }
                        
                        if (killed) {
                            LOGGER.at(Level.INFO).log("%s killed %s at %d,%d,%d", attackerName, mobName, x, y, z);
                        } else {
                            LOGGER.at(Level.INFO).log("%s punched %s (HP: %.1f -> %.1f) at %d,%d,%d", attackerName, mobName, healthBefore, healthAfter, x, y, z);
                        }
                    }
                }
            }
        }

        @Nullable
        @Override
        public com.hypixel.hytale.component.query.Query<EntityStore> getQuery() {
            return Archetype.empty();
        }
    }

    private static class InventoryChangeLogSystem extends EntityEventSystem<EntityStore, InventoryChangeEvent> {
        InventoryChangeLogSystem() {
            super(InventoryChangeEvent.class);
        }

        @Override
        public void handle(int index, @Nonnull ArchetypeChunk<EntityStore> chunk, @Nonnull Store<EntityStore> store, @Nonnull CommandBuffer<EntityStore> buffer, @Nonnull InventoryChangeEvent event) {
            ItemContainer container = event.getItemContainer();
            
            if (container == null) return;
            
            String containerType = container.getClass().getSimpleName();
            
            Ref<EntityStore> ref = chunk.getReferenceTo(index);
            String playerName = getPlayerName(store, ref);
            
            if (playerName == null) return;

            String playerKey = playerName;
            
            var txn = event.getTransaction();
            
            if (txn == null) return;
            
            String itemName = "unknown";
            int quantity = 0;
            String action = "unknown";
            int posX = 0, posY = 0, posZ = 0;
            boolean foundPos = false;
            String blockName = null;
            
            if (txn instanceof ItemStackTransaction itemTxn) {
                if (!itemTxn.succeeded()) return;
                if (itemTxn.getAction() == null) return;
                if (itemTxn.getQuery() == null || itemTxn.getQuery().getItem() == null) return;
                
                action = itemTxn.getAction().isRemove() ? "took" : "put";
                itemName = itemTxn.getQuery().getItem().getId();
                quantity = itemTxn.getQuery().getQuantity();
                
                if ("SimpleItemContainer".equals(containerType)) {
                    Vector3i storedPos = lastContainerUse.get(playerKey);
                    if (storedPos != null) {
                        posX = storedPos.getX();
                        posY = storedPos.getY();
                        posZ = storedPos.getZ();
                        foundPos = true;
                    }
                    
                    blockName = lastContainerBlock.get(playerKey);
                    
                    if (!foundPos || blockName == null) {
                        return;
                    }
                    
                    long now = System.currentTimeMillis();
                    if (now - lastCleanup > LOG_COOLDOWN_MS) {
                        recentLogs.clear();
                        lastCleanup = now;
                    }
                    
                    String logKey = String.format("%s:%s:%s:%d:%s:%d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                    if (recentLogs.contains(logKey)) {
                        return;
                    }
                    recentLogs.add(logKey);
                    
                    LOGGER.at(Level.INFO).log("%s %s %s x%d from %s at %d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                    return;
                }
            } else if (txn instanceof com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction moveTxn) {
                if (!moveTxn.succeeded()) {
                    return;
                }
                
                var moveType = moveTxn.getMoveType();
                if (moveType == null) return;
                
                boolean takingFromContainer = moveType.name().contains("TO_SELF");
                boolean puttingToContainer = moveType.name().contains("FROM_SELF");

                if (!takingFromContainer && !puttingToContainer) {
                    return;
                }

                if (takingFromContainer && puttingToContainer) {
                    return;
                }
                
                ItemContainer otherContainer = moveTxn.getOtherContainer();
                if (otherContainer == null) {
                    return;
                }
                
                String otherContainerType = otherContainer.getClass().getSimpleName();
                
                if (container.equals(otherContainer)) {
                    return;
                }
                
                Vector3i storedPos = lastContainerUse.get(playerKey);
                if (storedPos != null) {
                    posX = storedPos.getX();
                    posY = storedPos.getY();
                    posZ = storedPos.getZ();
                    foundPos = true;
                }
                
                if ("SimpleItemContainer".equals(containerType) && "SimpleItemContainer".equals(otherContainerType)) {
                    if (!foundPos) {
                        return;
                    }
                }
                
                if (!foundPos) {
                    return;
                }
                
                blockName = lastContainerBlock.get(playerKey);
                if (blockName == null) {
                    blockName = otherContainerType;
                }
                
                if (takingFromContainer) {
                    action = "took";
                } else {
                    action = "put";
                }
                
                var addTxn = moveTxn.getAddTransaction();
                var removeTxn = moveTxn.getRemoveTransaction();
                
                if (removeTxn != null && removeTxn.getSlotBefore() != null && removeTxn.getSlotBefore().getItem() != null) {
                    itemName = removeTxn.getSlotBefore().getItem().getId();
                    quantity = removeTxn.getSlotBefore().getQuantity();
                } else if (addTxn instanceof ItemStackTransaction itemAddTxn) {
                    var query = itemAddTxn.getQuery();
                    if (query != null && query.getItem() != null) {
                        itemName = query.getItem().getId();
                        quantity = query.getQuantity();
                    } else {
                        return;
                    }
                } else if (addTxn instanceof ItemStackSlotTransaction slotAddTxn) {
                    var slotBefore = slotAddTxn.getSlotBefore();
                    if (slotBefore != null && slotBefore.getItem() != null) {
                        itemName = slotBefore.getItem().getId();
                        quantity = slotBefore.getQuantity();
                    } else {
                        return;
                    }
                } else {
                    return;
                }
                
                long now = System.currentTimeMillis();
                if (now - lastCleanup > LOG_COOLDOWN_MS) {
                    recentLogs.clear();
                    lastCleanup = now;
                }
                
                String logKey = String.format("%s:%s:%s:%d:%s:%d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                if (recentLogs.contains(logKey)) {
                    return;
                }
                recentLogs.add(logKey);
                
                LOGGER.at(Level.INFO).log("%s %s %s x%d from %s at %d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                return;
            } else if (txn instanceof ItemStackSlotTransaction slotTxn) {
                if (!slotTxn.succeeded()) return;
                
                if ("SimpleItemContainer".equals(containerType)) {
                    Vector3i storedPos = lastContainerUse.get(playerKey);
                    if (storedPos == null) {
                        return;
                    }
                } else if (txn instanceof com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction) {
                    return;
                }
                
                Vector3i storedPos = lastContainerUse.get(playerKey);
                if (storedPos != null) {
                    posX = storedPos.getX();
                    posY = storedPos.getY();
                    posZ = storedPos.getZ();
                    foundPos = true;
                }
                
                blockName = foundPos ? lastContainerBlock.get(playerKey) : containerType;
                
                action = slotTxn.getAction().isRemove() ? "took" : "put";
                
                var slotBefore = slotTxn.getSlotBefore();
                if (slotBefore != null && slotBefore.getItem() != null) {
                    itemName = slotBefore.getItem().getId();
                    quantity = slotBefore.getQuantity();
                } else {
                    var query = slotTxn.getQuery();
                    if (query != null && query.getItem() != null) {
                        itemName = query.getItem().getId();
                        quantity = query.getQuantity();
                    } else {
                        return;
                    }
                }
                
                if (!foundPos) {
                    return;
                }
                
                long now = System.currentTimeMillis();
                if (now - lastCleanup > LOG_COOLDOWN_MS) {
                    recentLogs.clear();
                    lastCleanup = now;
                }
                
                String logKey = String.format("%s:%s:%s:%d:%s:%d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                if (recentLogs.contains(logKey)) {
                    return;
                }
                recentLogs.add(logKey);
                
                LOGGER.at(Level.INFO).log("%s %s %s x%d from %s at %d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                return;
            } else if (txn instanceof com.hypixel.hytale.server.core.inventory.transaction.ClearTransaction clearTxn) {
                if (!clearTxn.succeeded()) return;
                
                if ("SimpleItemContainer".equals(containerType)) {
                    return;
                }
                
                Vector3i storedPos = lastContainerUse.get(playerKey);
                if (storedPos != null) {
                    posX = storedPos.getX();
                    posY = storedPos.getY();
                    posZ = storedPos.getZ();
                    foundPos = true;
                }
                
                blockName = foundPos ? lastContainerBlock.get(playerKey) : containerType;
                
                action = "took";
                itemName = "all";
                quantity = 0;
                
                if (!foundPos) {
                    return;
                }
                
                long now = System.currentTimeMillis();
                if (now - lastCleanup > LOG_COOLDOWN_MS) {
                    recentLogs.clear();
                    lastCleanup = now;
                }
                
                String logKey = String.format("%s:%s:%s:%d:%s:%d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                if (recentLogs.contains(logKey)) {
                    return;
                }
                recentLogs.add(logKey);
                
                LOGGER.at(Level.INFO).log("%s %s %s x%d from %s at %d,%d,%d", playerName, action, itemName, quantity, blockName, posX, posY, posZ);
                return;
            } else {
                return;
            }
        }

        @Nullable
        @Override
        public com.hypixel.hytale.component.query.Query<EntityStore> getQuery() {
            return Archetype.empty();
        }
    }

    @Nullable
    private static String getPlayerName(@Nonnull Store<EntityStore> store, @Nullable Ref<EntityStore> ref) {
        if (ref == null || !ref.isValid()) return null;
        PlayerRef playerRef = store.getComponent(ref, PlayerRef.getComponentType());
        if (playerRef == null) return null;
        return playerRef.getUsername();
    }
}

package uz.abdu.deathban;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Persistent per-player death count and temporary ban expiration timestamps.
 */
public class DeathBanData extends SavedData {
    private static final String DATA_NAME = "deathban_data";

    public static class PlayerRecord {
        public int deaths;
        public long banUntilMillis;

        public PlayerRecord(int deaths, long banUntilMillis) {
            this.deaths = deaths;
            this.banUntilMillis = banUntilMillis;
        }
    }

    private final Map<UUID, PlayerRecord> records = new HashMap<>();

    public static SavedData.Factory<DeathBanData> factory() {
        return new SavedData.Factory<>(DeathBanData::new, DeathBanData::load, null);
    }

    public static DeathBanData get(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(factory(), DATA_NAME);
    }

    public static DeathBanData load(CompoundTag tag, HolderLookup.Provider registries) {
        DeathBanData data = new DeathBanData();
        ListTag list = tag.getList("players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            UUID uuid = entry.getUUID("uuid");
            int deaths = entry.getInt("deaths");
            long banUntil = entry.getLong("banUntil");
            data.records.put(uuid, new PlayerRecord(deaths, banUntil));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, PlayerRecord> entry : records.entrySet()) {
            CompoundTag playerTag = new CompoundTag();
            playerTag.putUUID("uuid", entry.getKey());
            playerTag.putInt("deaths", entry.getValue().deaths);
            playerTag.putLong("banUntil", entry.getValue().banUntilMillis);
            list.add(playerTag);
        }
        tag.put("players", list);
        return tag;
    }

    public PlayerRecord getRecord(UUID uuid) {
        return records.getOrDefault(uuid, new PlayerRecord(0, 0L));
    }

    public PlayerRecord recordDeath(UUID uuid, long millisPerDeath) {
        PlayerRecord rec = records.computeIfAbsent(uuid, k -> new PlayerRecord(0, 0L));
        rec.deaths += 1;
        long banDuration = millisPerDeath * rec.deaths;
        rec.banUntilMillis = System.currentTimeMillis() + banDuration;
        setDirty();
        return rec;
    }

    public void clearBan(UUID uuid) {
        PlayerRecord rec = records.get(uuid);
        if (rec != null && rec.banUntilMillis != 0L) {
            rec.banUntilMillis = 0L;
            setDirty();
        }
    }

    public void resetPlayer(UUID uuid) {
        if (records.remove(uuid) != null) {
            setDirty();
        }
    }
}

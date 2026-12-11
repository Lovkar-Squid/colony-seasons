package me.lovkar.seasons.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * The packets of this mod. Protocol version "2" since S10e (the Workshop's storage upgrade: a packet to the server and
 * a new module on the hut's page), "3" since 0.2.0 Q11 (the wand's marks to the client), "4" since 0.4.0 S1 (the
 * Workshop's Style tab: the choose-style packet to the server and a new module on the hut's page, so a 0.3.0 client
 * and a 0.4.0 server do not talk past each other): a change to a packet's layout, or a new packet, bumps it.
 */
public final class SeasonsNetwork {
    public static final String PROTOCOL_VERSION = "4";

    private SeasonsNetwork() {
    }

    public static void registerPayloads(final RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL_VERSION)
                .playToClient(SeasonStatePayload.TYPE, SeasonStatePayload.STREAM_CODEC, SeasonStatePayload::handle)
                .playToServer(UpgradeStoragePayload.TYPE, UpgradeStoragePayload.STREAM_CODEC, UpgradeStoragePayload::handle)
                .playToServer(ChooseStylePayload.TYPE, ChooseStylePayload.STREAM_CODEC, ChooseStylePayload::handle)
                .playToClient(StreetMarksPayload.TYPE, StreetMarksPayload.STREAM_CODEC, StreetMarksPayload::handle);
    }
}

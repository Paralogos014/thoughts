package com.mcspacesim.thoughts;

import com.google.gson.Gson;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

@Mod(Thoughts.ID)
public final class Thoughts {
    public static final String ID = "thoughts";
    public Thoughts(IEventBus bus) {
        if (FMLEnvironment.dist == Dist.CLIENT) com.mcspacesim.thoughts.client.ThoughtClient.install(bus);
        bus.addListener(Thoughts::network);
        NeoForge.EVENT_BUS.addListener(Thoughts::commands);
    }

    /** Optional one-way channel. A server never receives notebooks, checkmarks, searches or reminders. */
    public record Letter(String id, String title, String text, boolean ephemeral) implements CustomPacketPayload {
        static final Type<Letter> TYPE = new Type<>(ResourceLocation.parse("thoughts:listen"));
        static final StreamCodec<RegistryFriendlyByteBuf,Letter> CODEC = StreamCodec.of(
            (b,s) -> { b.writeUtf(s.id,64); b.writeUtf(s.title,64); b.writeUtf(s.text,1024); b.writeBoolean(s.ephemeral); },
            b -> new Letter(b.readUtf(64),b.readUtf(64),b.readUtf(1024),b.readBoolean()));
        @Override public Type<Letter> type(){return TYPE;}
        @Override public String toString(){return "Thoughts.Letter[private]";}
    }
    public static boolean send(ServerPlayer player, String id, String title, String text, boolean ephemeral) {
        if (player.connection == null || !NetworkRegistry.hasChannel(player.connection, Letter.TYPE.id())) return false;
        if (id.isBlank() || id.length()>64 || title.isBlank() || title.length()>64 || text.length()>1024) return false;
        PacketDistributor.sendToPlayer(player,new Letter(id,title,text,ephemeral));
        return true;
    }

    /** A separate, optional server-to-owner channel. It never carries a notebook or a client response. */
    public record Observation(String id, String title, String body) implements CustomPacketPayload {
        public static final Type<Observation> TYPE = new Type<>(ResourceLocation.parse("thoughts:creature_observation"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Observation> CODEC = StreamCodec.of(
                (b,m) -> { b.writeUtf(m.id,48); b.writeUtf(m.title,40); b.writeUtf(m.body,140); },
                b -> new Observation(b.readUtf(48),b.readUtf(40),b.readUtf(140)));

        public Observation {
            if (!valid(id,title,body)) throw new IllegalArgumentException("Invalid observation");
        }
        private static boolean valid(String id, String title, String body) {
            return ObservationNotes.validId(id) && plain(title,40,false) && plain(body,140,true);
        }
        private static boolean plain(String text, int limit, boolean multiline) {
            return text!=null && text.length()<=limit && !text.isBlank() && text.codePoints().noneMatch(c ->
                    c=='§' || Character.getType(c)==Character.SURROGATE
                    || Character.isISOControl(c) && !(multiline && (c=='\r' || c=='\n')));
        }
        @Override public Type<Observation> type() { return TYPE; }
        @Override public String toString() { return "Thoughts.Observation[private]"; }
    }

    /** True means dispatched on a negotiated channel. The server cannot inspect local acceptance. */
    public static boolean observe(ServerPlayer player, String id, String title, String body) {
        if (player==null || player.connection==null || !Observation.valid(id,title,body)
                || !NetworkRegistry.hasChannel(player.connection,Observation.TYPE.id())) return false;
        PacketDistributor.sendToPlayer(player,new Observation(id,title,body));
        return true;
    }

    /** Optional, bounded snapshot. Empty withdraws the entire current publication on this connection. */
    public record Publication(Briefing value) implements CustomPacketPayload {
        static final Type<Publication> TYPE = new Type<>(ResourceLocation.parse("thoughts:briefing"));
        static final StreamCodec<RegistryFriendlyByteBuf,Publication> CODEC = StreamCodec.of(
            (b,m) -> {
                var v=m.value;
                b.writeUtf(v.scope(),48); b.writeUtf(v.peopleTitle(),24); b.writeUtf(v.plansTitle(),24);
                b.writeUtf(v.primaryLabel(),24); b.writeUtf(v.secondaryLabel(),24);
                b.writeByte(v.people().size());
                for(var p:v.people()) {
                    b.writeUtf(p.id(),48); b.writeUtf(p.title(),64); b.writeUtf(p.text(),512);
                }
                b.writeByte(v.plans().size());
                for(var p:v.plans()) {
                    b.writeUtf(p.id(),48); b.writeUtf(p.title(),64); b.writeUtf(p.text(),512);
                    b.writeByte(p.steps().size());
                    for(var s:p.steps()) {
                        b.writeUtf(s.id(),48); b.writeUtf(s.text(),128);
                        b.writeByte(s.after().size());
                        for (var id:s.after()) b.writeUtf(id,48);
                    }
                }
            }, b -> {
                var scope=b.readUtf(48); var peopleTitle=b.readUtf(24); var plansTitle=b.readUtf(24);
                var primary=b.readUtf(24); var secondary=b.readUtf(24);
                var people=new java.util.ArrayList<Briefing.Subject>();
                var plans=new java.util.ArrayList<Briefing.Plan>();
                for(int i=count(b,30);i>0;i--)
                    people.add(new Briefing.Subject(b.readUtf(48),b.readUtf(64),b.readUtf(512)));
                for(int i=count(b,3);i>0;i--) {
                    var id=b.readUtf(48); var title=b.readUtf(64); var text=b.readUtf(512);
                    var steps=new java.util.ArrayList<Briefing.Step>();
                    for(int j=count(b,16);j>0;j--) {
                        var sid=b.readUtf(48); var prompt=b.readUtf(128);
                        var after=new java.util.ArrayList<String>();
                        for(int k=count(b,15);k>0;k--) after.add(b.readUtf(48));
                        steps.add(new Briefing.Step(sid,prompt,after));
                    }
                    plans.add(new Briefing.Plan(id,title,text,steps));
                }
                return new Publication(new Briefing(scope,peopleTitle,plansTitle,primary,secondary,people,plans));
            });
        private static int count(RegistryFriendlyByteBuf b,int max) {
            int n=b.readUnsignedByte();
            if(n>max) throw new IllegalArgumentException("Invalid publication size");
            return n;
        }
        @Override public Type<Publication> type(){return TYPE;}
        @Override public String toString(){return "Thoughts.Publication[private]";}
    }
    public static boolean publish(ServerPlayer player, Briefing value) {
        if (player.connection==null || !NetworkRegistry.hasChannel(player.connection,Publication.TYPE.id())) return false;
        PacketDistributor.sendToPlayer(player,new Publication(value));
        return true;
    }
    private static void network(RegisterPayloadHandlersEvent e) {
        e.registrar("1").optional().playToClient(Observation.TYPE, Observation.CODEC, (m,ctx) ->
            ctx.enqueueWork(() -> {
                if (net.minecraft.client.Minecraft.getInstance().getConnection()==ctx.listener())
                    com.mcspacesim.thoughts.client.ThoughtClient.receive(m);
            }));
        e.registrar("1").optional().playToClient(Publication.TYPE, Publication.CODEC, (m,ctx) ->
            ctx.enqueueWork(() -> {
                if (net.minecraft.client.Minecraft.getInstance().getConnection()==ctx.listener())
                    com.mcspacesim.thoughts.client.ThoughtClient.receive(m.value);
            }));
        e.registrar("1").optional().playToClient(Letter.TYPE, Letter.CODEC, (m,ctx) ->
            ctx.enqueueWork(() -> {
                if (net.minecraft.client.Minecraft.getInstance().getConnection()==ctx.listener())
                    com.mcspacesim.thoughts.client.ThoughtClient.receive(m);
            }));
    }

    /** Trusted map author data only. The command names an entry, never a file or message body. */
    public record Preset(String id, String title, String text) {
        public static List<Preset> read(Path path) throws IOException {
            if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) return List.of();
            if (Files.size(path)>131072) throw new IOException("Oversized message list");
            Preset[] data = new Gson().fromJson(Files.readString(path), Preset[].class);
            if (data==null || data.length>64) throw new IOException();
            var names = new java.util.HashSet<String>();
            for (Preset p : data) {
                if (p==null || p.id==null || !p.id.matches("[a-z0-9_-]{1,48}") || !names.add(p.id) ||
                        p.title==null || p.title.isBlank() || p.title.length()>64 ||
                        p.text==null || p.text.isBlank() || p.text.length()>1024)
                    throw new IOException("Invalid message entry");
            }
            return List.of(data);
        }
        @Override public String toString(){return "Thoughts.Preset[private]";}
    }

    private static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("thoughts").requires(s -> s.hasPermission(2))
            .then(Commands.literal("listen").then(Commands.argument("players", EntityArgument.players())
            .then(Commands.argument("id", StringArgumentType.word()).executes(ctx -> {
                var source = ctx.getSource();
                String id = StringArgumentType.getString(ctx,"id");
                try {
                    var path = source.getServer().getWorldPath(LevelResource.ROOT).resolve("thoughts-messages.json");
                    for (Preset p : Preset.read(path)) if (p.id.equals(id)) {
                        int count=0;
                        for (var player:EntityArgument.getPlayers(ctx,"players"))
                            if (send(player,p.id,p.title,p.text,false)) count++;
                        int result=count;
                        source.sendSuccess(() -> Component.literal("已投递给 "+result+" 名在线玩家"),false);
                        return count;
                    }
                } catch (IOException | RuntimeException ignored) { /* never echo private preset values */ }
                source.sendFailure(Component.literal("请检查存档中的 thoughts-messages.json 及消息编号。"));
                return 0;
            })))));
    }
}

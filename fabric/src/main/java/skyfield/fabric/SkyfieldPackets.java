package skyfield.fabric;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class SkyfieldPackets {
	private SkyfieldPackets() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(OpenPanel.TYPE, OpenPanel.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(AudioFrame.TYPE, AudioFrame.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(PanelAction.TYPE, PanelAction.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(MicFrame.TYPE, MicFrame.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CableEditRequest.TYPE, CableEditRequest.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SetCableLabel.TYPE, SetCableLabel.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(CableShowRequest.TYPE, CableShowRequest.CODEC);
	}

	public record OpenPanel(String json) implements CustomPacketPayload {
		public static final Type<OpenPanel> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "open_panel"));
		static final StreamCodec<RegistryFriendlyByteBuf, OpenPanel> CODEC = StreamCodec.of(
			(buf, payload) -> buf.writeUtf(payload.json, 32767),
			buf -> new OpenPanel(buf.readUtf(32767))
		);

		@Override
		public Type<OpenPanel> type() {
			return TYPE;
		}
	}

	public record PanelAction(long pos, String op, String arg) implements CustomPacketPayload {
		public static final Type<PanelAction> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "panel_action"));
		static final StreamCodec<RegistryFriendlyByteBuf, PanelAction> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeLong(payload.pos);
				buf.writeUtf(payload.op, 32);
				buf.writeUtf(payload.arg, 64);
			},
			buf -> new PanelAction(buf.readLong(), buf.readUtf(32), buf.readUtf(64))
		);

		@Override
		public Type<PanelAction> type() {
			return TYPE;
		}
	}

	public record AudioFrame(long pos, byte[] pcm) implements CustomPacketPayload {
		public static final Type<AudioFrame> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "audio_frame"));
		static final StreamCodec<RegistryFriendlyByteBuf, AudioFrame> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeLong(payload.pos);
				buf.writeByteArray(payload.pcm);
			},
			buf -> new AudioFrame(buf.readLong(), buf.readByteArray())
		);

		@Override
		public Type<AudioFrame> type() {
			return TYPE;
		}
	}

	public record MicFrame(long pos, byte[] pcm) implements CustomPacketPayload {
		public static final Type<MicFrame> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "mic_frame"));
		static final StreamCodec<RegistryFriendlyByteBuf, MicFrame> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeLong(payload.pos);
				buf.writeByteArray(payload.pcm);
			},
			buf -> new MicFrame(buf.readLong(), buf.readByteArray())
		);

		@Override
		public Type<MicFrame> type() {
			return TYPE;
		}
	}

	public record CableEditRequest() implements CustomPacketPayload {
		public static final Type<CableEditRequest> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "cable_edit_request"));
		static final StreamCodec<RegistryFriendlyByteBuf, CableEditRequest> CODEC = StreamCodec.unit(new CableEditRequest());

		@Override
		public Type<CableEditRequest> type() {
			return TYPE;
		}
	}

	public record SetCableLabel(long source, long target, String label) implements CustomPacketPayload {
		public static final Type<SetCableLabel> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "set_cable_label"));
		static final StreamCodec<RegistryFriendlyByteBuf, SetCableLabel> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeLong(payload.source);
				buf.writeLong(payload.target);
				buf.writeUtf(payload.label, 48);
			},
			buf -> new SetCableLabel(buf.readLong(), buf.readLong(), buf.readUtf(48))
		);

		@Override
		public Type<SetCableLabel> type() {
			return TYPE;
		}
	}

	public record CableShowRequest() implements CustomPacketPayload {
		public static final Type<CableShowRequest> TYPE = new Type(Identifier.fromNamespaceAndPath("skyfield", "cable_show_request"));
		static final StreamCodec<RegistryFriendlyByteBuf, CableShowRequest> CODEC = StreamCodec.unit(new CableShowRequest());

		@Override
		public Type<CableShowRequest> type() {
			return TYPE;
		}
	}
}

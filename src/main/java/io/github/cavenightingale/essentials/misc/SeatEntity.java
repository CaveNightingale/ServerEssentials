package io.github.cavenightingale.essentials.misc;

import java.util.HashMap;
import java.util.List;

import io.github.cavenightingale.essentials.compat.MinecraftCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

public class SeatEntity extends ArmorStand {
	private final BlockPos seatPos;
	private final BlockState seatState;

	private static final HashMap<BlockPos, SeatEntity> seats = new HashMap<>();

	public SeatEntity(EntityType<? extends ArmorStand> entityType, Level world, BlockPos pos) {
		super(entityType, world);
		seatPos = pos;
		seatState = world.getBlockState(seatPos);
		setNoGravity(true);
		setInvisible(true);
		MinecraftCompat.makeInvulnerable(this);
	}

	public static boolean isSeat(BlockState state) {
		if(state.getBlock() instanceof SlabBlock) {
			return state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
		} else if(state.getBlock() instanceof StairBlock) {
			return state.getValue(StairBlock.HALF) == Half.BOTTOM;
		}
		return false;
	}

	public static boolean sit(ServerPlayer player, BlockPos pos, double offset) {
		assert player.level().getServer() != null;
		if(!player.onGround())
			return false;
		if(player.getVehicle() != null)
			return false;
		SeatEntity prev = seats.get(pos);
		if(prev != null && !prev.isRemoved()) {
			List.copyOf(prev.getPassengers()).forEach(Entity::stopRiding);
			prev.discardSeat();
		}
		SeatEntity entity = new SeatEntity(MinecraftCompat.armorStandType(), player.level(), pos);
		Vec3 pos1 = Vec3.atCenterOf(pos);
		entity.snapTo(pos1.x(), pos1.y() - 2.2 - offset, pos1.z());
		player.level().addFreshEntity(entity);
		player.startRiding(entity, true, true);
		seats.put(pos, entity);
		return true;
	}

	public void discardSeat() {
		seats.remove(seatPos, this);
		if (!isRemoved()) {
			discard();
		}
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 hit) {
		return InteractionResult.PASS;
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		if (getPassengers().isEmpty()) {
			discardSeat();
		}
	}

	@Override
	public void travel(Vec3 movementInput) {
	}

	@Override
	public void tick() {
		if(!level().getBlockState(seatPos).equals(seatState)) {
			List.copyOf(getPassengers()).forEach(Entity::stopRiding);
		}
		if(getPassengers().isEmpty()) {
			discardSeat();
		}
	}
}

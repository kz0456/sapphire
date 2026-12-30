package dev.sui.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NetHandlerPlayClient.class)
public abstract class ScoreboardTeamPacketsMixin {
  @WrapOperation(method = "handleTeams", at = @At(value = "INVOKE",
      target = "Lnet/minecraft/scoreboard/Scoreboard;removePlayerFromTeam(Ljava/lang/String;Lnet/minecraft/scoreboard/ScorePlayerTeam;)V"),
      require = 1)
  private void sui$removeCurrentTeamMember(Scoreboard board, String player, ScorePlayerTeam team, Operation<Void> remove) {
    // a delayed or repeated removal must leave the player's current team alone
    if (team != null && board.getPlayersTeam(player) == team) {
      remove.call(board, player, team);
    }
  }
}

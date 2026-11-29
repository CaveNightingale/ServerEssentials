package io.github.cavenightingale.essentials.utils;

import java.lang.reflect.Type;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;

public class ServerTranslation {

	public static ServerTranslation formats = Config.load(ServerTranslation.class, "translation");

	public record Node(String[] fmt) {
		public Node(String fmts) {
			this(fmts.split("\\{}", Integer.MAX_VALUE));
		}

		public MutableComponent format(Object... args) {
			return Component.literal(formatAsString(args));
		}

		public String formatAsString(Object... args) {
			StringBuilder builder = new StringBuilder();
			for (int i = 0; i < Math.max(fmt.length, args.length); i++) {
				if(fmt.length > i)
					builder.append(fmt[i]);
				if(args.length > i)
					builder.append(args[i]);
			}
			return builder.toString();
		}
	}

	public static class Adapter implements JsonSerializer<Node>, JsonDeserializer<Node> {

		@Override
		public Node deserialize(JsonElement json, Type typeOfT, JsonDeserializationContext context) throws JsonParseException {
			return new Node(json.getAsString());
		}

		@Override
		public JsonElement serialize(Node src, Type typeOfSrc, JsonSerializationContext context) {
			return new JsonPrimitive(String.join("{}", src.fmt));
		}
	}

	public Node esspermCommandNotFoundToSet = new Node("找不到命令，无法设置权限"),
			esspermCommandNotFoundToGet = new Node("找不到命令，无法列举权限"),
			esspermCommandPermissionSetted = new Node("已设置命令{}的权限为{}"),
			esspermCommandPermissionSettedRecursion = new Node("已递归设置命令{}的权限为{}"),
			esspermCommandOperatorList = new Node("服务器管理员列表：{}"),
			esspermCommandPermissionUseVanilla = new Node("命令{}使用原版权限系统"),
			esspermCommandPermissionUseModded = new Node("命令{}需要权限{}"),
			esspermUsermodOpChanged = new Node("已更改{}的管理员信息"),
			warpSetted = new Node("已设置传送点'{}'"),
			warpNotFound = new Node("找不到该传送点"),
			warpDeleted = new Node("已删除传送点'{}'"),
			warpLocation = new Node("位于{}({})"),
			tpaAccepted = new Node("请求已被接受"),
			tpaDenied = new Node("请求已被拒绝"),
			tpaCancelled = new Node("请求已被取消"),
			tpaFromMsg = new Node("正在请求传送到{}"),
			tpaFromMsgReverse = new Node("正在请求{}传送到你这里"),
			tpaToMsg = new Node("{}请求传送到你的位置，你有两分钟时间处理"),
			tpaToMsgReverse = new Node("{}请求你传送到其位置，你有两分钟时间处理"),
			tpaSuggestAccept = new Node("/tpaccept同意请求"),
			tpaSuggestDeny = new Node("/tpdeny拒绝请求"),
			miscFlyEnabled = new Node("飞行模式已开启"),
			miscFlyDisabled = new Node("飞行模式已关闭"),
			miscFlyUnsupported = new Node("你不能操作旁观或者创造模式的玩家"),
			miscAfkLeave = new Node("- {}暂时离开了"),
			miscAfkBack = new Node("+ {}回来了"),
			miscSitFailed = new Node("你现在不能坐下"),
			homeDeath = new Node("上次死亡位置"),
			homeSpawn = new Node("上次设置重生点位置"),
			sessUpdated = new Node("已尝试更新配置文件"),
			sessReloaded = new Node("已尝试重新载入配置文件"),
			sessViewDistance = new Node("目前服务器视距为{}"),
			sessViewDistanceUpdated = new Node("服务器视距已调整为{}"),
			skullGiven = new Node("已给予{}一个{}的头颅"),
			fwhitelistResolving = new Node("正在查询基岩版玩家{}"),
			fwhitelistInvalidConfig = new Node("fwhitelist 配置无效，请检查用户名前缀"),
			fwhitelistNotFound = new Node("找不到 Xbox 玩家{}"),
			fwhitelistApiFailed = new Node("Geyser Global API 查询失败，请查看控制台并稍后重试"),
			fwhitelistAlreadyAdded = new Node("{}已在白名单中"),
			fwhitelistNotWhitelisted = new Node("{}不在白名单中"),
			fwhitelistAdded = new Node("已将{}（{}）加入白名单"),
			fwhitelistRemoved = new Node("已将{}（{}）移出白名单"),
			manIllegalPath = new Node("所要查看的帮助页面路径无效"),
			manFailed = new Node("无法展示页面，请联系管理员"),
			manNotFound = new Node("找不到页面"),
			guiMain = new Node("ServerEssentials"),
			guiLocations = new Node("地点"),
			guiSetPrivateLocation = new Node("设置私有地点"),
			guiDeletePrivateLocation = new Node("删除私有地点"),
			guiTransfers = new Node("玩家传送"),
			guiTransferTarget = new Node("传送 · {}"),
			guiInventories = new Node("跨服背包"),
			guiUtilities = new Node("常用功能"),
			guiManual = new Node("手册"),
			guiManualEntry = new Node("手册 · {}"),
			guiBackToMain = new Node("返回主菜单"),
			guiBackToLocations = new Node("返回地点"),
			guiBackToPlayers = new Node("返回玩家列表"),
			guiManualHome = new Node("返回手册主页"),
			guiPreviousPage = new Node("上一页"),
			guiNextPage = new Node("下一页"),
			guiPageNumber = new Node("第 {} / {} 页"),
			guiUnavailable = new Node("这个操作当前不可用。"),
			guiNoActions = new Node("目前没有可用的操作。"),
			guiNoAvailableLocations = new Node("没有可用的私有或公共地点。"),
			guiNoPrivateLocationsToDelete = new Node("没有可删除的私有地点。"),
			guiNoOtherPlayers = new Node("目前没有其他在线玩家。"),
			guiNoRequests = new Node("没有可处理的传送请求。"),
			guiPrivateLocationEntry = new Node("私有 · {}"),
			guiPublicLocationEntry = new Node("公共 · {}"),
			guiDefaultPrivateLocation = new Node("前往默认私有地点"),
			guiHomeName = new Node("名称"),
			guiHomeDescription = new Node("描述（可选）"),
			guiSaveHome = new Node("保存当前位置"),
			guiInvalidPrivateLocation = new Node("请输入有效的私有地点名称和描述。"),
			guiPrivateLocationSaved = new Node("已设置私有地点「{}」"),
			guiPrivateLocationDeleted = new Node("已删除私有地点「{}」"),
			guiDeleteHomePrompt = new Node("删除「{}」？"),
			guiConfirmDelete = new Node("确认删除"),
			guiBackToPrivateLocations = new Node("返回私有地点列表"),
			guiAcceptRequests = new Node("接受传送请求（{}）"),
			guiDenyRequests = new Node("拒绝传送请求（{}）"),
			guiQuickAcceptRequest = new Node("接受传送请求"),
			guiQuickDenyRequest = new Node("拒绝传送请求"),
			guiCancelRequests = new Node("取消已发出的请求（{}）"),
			guiRequestTeleport = new Node("请求传送到对方"),
			guiInviteTeleport = new Node("邀请对方传送到这里"),
			guiHat = new Node("交换手持物品和头盔"),
			guiFly = new Node("切换飞行"),
			guiAfk = new Node("切换挂机状态"),
			guiPing = new Node("查看延迟"),
			guiSit = new Node("坐下");

}

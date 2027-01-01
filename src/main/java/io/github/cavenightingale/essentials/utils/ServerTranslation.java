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
			esspermInvalidPermissionNode = new Node("无效的权限节点{}，请使用 namespace:path 格式"),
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
			sessConfigExported = new Node("已将当前配置导出到 {}"),
			sessConfigExportFailed = new Node("无法导出当前配置，请查看服务器日志"),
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
			serverTargets = new Node("可切换的子服 · "),
			serverTargetSeparator = new Node("、"),
			serverNoTargets = new Node("没有配置可切换的子服。"),
			serverUnavailable = new Node("无法切换到子服 {}"),
			serverTransferFailed = new Node("无法发起到子服 {} 的换服"),
			guiMain = new Node("ServerEssentials"),
			guiLocations = new Node("地点"),
			guiSetPrivateLocation = new Node("增加私有地点"),
			guiDeletePrivateLocation = new Node("删除私有地点"),
			guiTransfers = new Node("玩家传送"),
			guiTransferTarget = new Node("传送 · {}"),
			guiInventories = new Node("跨服背包"),
			guiOtherServers = new Node("其他子服"),
			guiNoOtherServers = new Node("没有配置可切换的子服。"),
			guiUtilities = new Node("常用功能"),
			guiManual = new Node("手册"),
			guiManualEntry = new Node("手册 · {}"),
			guiBackToMain = new Node("返回"),
			guiBackToLocations = new Node("返回"),
			guiBackToPlayers = new Node("返回"),
			guiManualHome = new Node("返回"),
			guiCopyUrl = new Node("复制网址到浏览器打开"),
			guiCopyCommand = new Node("复制命令到聊天栏执行"),
			guiCopyText = new Node("复制下方文字"),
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
			guiPrivateLocationSaved = new Node("已保存私有地点「{}」"),
			guiPrivateLocationDeleted = new Node("已删除私有地点「{}」"),
			guiDeleteHomePrompt = new Node("删除「{}」？"),
			guiConfirmDelete = new Node("确认删除"),
			guiBackToPrivateLocations = new Node("返回"),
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
			guiSit = new Node("坐下"),
			taskBack = new Node("返回"),
			guiTasks = new Node("工程列表"),
			taskClaimable = new Node("可认领"),
			taskClaimableCount = new Node("可认领（{}）"),
			taskMine = new Node("我的任务"),
			taskProjects = new Node("全部工程"),
			taskPublish = new Node("发布工程"),
			taskArchived = new Node("已归档"),
			taskEmpty = new Node("没有符合条件的任务。"),
			taskUrgentCount = new Node("你有 {} 项任务已逾期或将在 24 小时内到期。"),
			taskOverdueReminder = new Node("你有 {} 项工程任务已经逾期，可用 /task 查看。"),
			taskSearch = new Node("搜索"),
			taskSearchTitle = new Node("标题关键词（留空清除）"),
			taskCurrentSearch = new Node("搜索：{}"),
			taskFilter = new Node("筛选状态"),
			taskCurrentStatus = new Node("筛选：{}"),
			taskClearStatusFilter = new Node("清除筛选"),
			taskWaiting = new Node("未开始"),
			taskOpen = new Node("待认领"),
			taskUnassigned = new Node("待分配"),
			taskInProgress = new Node("进行中"),
			taskInReview = new Node("待验收"),
			taskDone = new Node("已完成"),
			taskApply = new Node("应用"),
			taskPath = new Node("工程路径：{}"),
			taskRow = new Node("{} · {}"),
			taskStatusLine = new Node("状态：{}"),
			taskPriorityLine = new Node("优先级：{}"),
			taskManagerLine = new Node("工程负责人：{}"),
			taskAssigneesLine = new Node("执行人：{}"),
			taskDescriptionLine = new Node("描述：{}"),
			taskCriteriaLine = new Node("完成标准：{}"),
			taskReviewNote = new Node("退回原因：{}"),
			taskDeadlineLine = new Node("截止日期（UTC）：{}"),
			taskOverdueLine = new Node("已逾期 · 截止日期（UTC）：{}"),
			taskChildProgress = new Node("子任务 · 已完成 {} / {}"),
			taskManage = new Node("管理任务"),
			taskEdit = new Node("编辑任务"),
			taskAddChild = new Node("添加子任务"),
			taskAssignments = new Node("指派玩家"),
			taskPlayerInput = new Node("在线玩家名"),
			taskPlayerNotFound = new Node("找不到该在线玩家。"),
			taskAssign = new Node("添加执行人"),
			taskUnassign = new Node("移除 {}"),
			taskClaim = new Node("认领"),
			taskLeave = new Node("退出任务"),
			taskSubmit = new Node("提交完成"),
			taskApprove = new Node("验收通过"),
			taskReturn = new Node("退回修改"),
			taskReopen = new Node("重新打开"),
			taskArchive = new Node("归档工程"),
			taskRestore = new Node("恢复工程"),
			taskArchivePrompt = new Node("归档后，工程及其子任务会从公开列表隐藏。"),
			taskNoteInput = new Node("退回原因"),
			taskTitleInput = new Node("任务标题"),
			taskDescriptionInput = new Node("描述（可选）"),
			taskCriteriaInput = new Node("完成标准（可选）"),
			taskDateInput = new Node("截止日期（UTC，YYYY-MM-DD，可选）"),
			taskPriorityInput = new Node("优先级（0–9）"),
			taskClaimableInput = new Node("允许玩家自行认领"),
			taskSave = new Node("保存"),
			taskViewCurrent = new Node("查看最新版本"),
			taskKeepDraft = new Node("继续编辑我的草稿"),
			taskChatEntry = new Node("{} · {} · {}"),
			taskUnavailable = new Node("工程列表暂时无法读取或保存。"),
			taskNotFound = new Node("找不到该任务。"),
			taskConflict = new Node("任务已被更新，请查看最新版本。"),
			taskInvalid = new Node("输入无效，请检查内容、日期和优先级。"),
			taskLimit = new Node("已达到任务数、层级或执行人数上限。"),
			taskWait = new Node("操作太快，请稍后重试。"),
			taskHelpRead = new Node("/task [overview|help] · list [页码] · list-all [任务或 -all] [页码] · detail <任务> · player [玩家] [页码]"),
			taskHelpEdit = new Node("/task add <任务路径> [描述] · rename <任务> <新标题> · change / criteria <任务> [内容]"),
			taskHelpAssign = new Node("/task deadline <任务> <天数|clear> · priority <任务> <0–9|clear> · claimable <任务> <true|false> · res / unres <任务> [玩家…|-all]"),
			taskHelpStatus = new Node("/task claim / leave / submit / done / undone / approve <任务> · return <任务> <理由>"),
			taskHelpAdmin = new Node("/task archive / restore / remove <任务>。任务可用 UUID 或点号分隔的路径，中文和含空格的路径可用单引号。"),
			taskOverview = new Node("工程任务概览"),
			taskOverviewEmpty = new Node("没有即将到期、已逾期或设有优先级的未完成任务。"),
			taskOverviewHint = new Node("使用 /task list 查看工程，/task help 查看命令。"),
			taskAmbiguous = new Node("有多个同名任务，请用 /task list-all 查看并使用任务 UUID。"),
			taskExists = new Node("已有同名任务。"),
			taskAssigneeNotFound = new Node("该玩家未被指派到此任务。"),
			taskAmbiguousAssignee = new Node("有多个同名执行人，请从工程列表按人移除。"),
			taskRemoved = new Node("已删除「{}」，共移除 {} 项任务。"),
			taskCliInvalid = new Node("参数无效，请查看 /task help。");

}

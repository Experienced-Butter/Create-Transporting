package com.experiencedbutter.villagetransit.freight.market;

import com.experiencedbutter.villagetransit.freight.TradeOrganization;
import com.experiencedbutter.villagetransit.freight.service.FreightWorldData;
import com.experiencedbutter.villagetransit.network.OrgDataPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/** Organization management backend: list own organizations, create, members, leave, dissolve. */
public final class OrganizationService {

    private OrganizationService() {
    }

    public static OrgDataPayload buildData(ServerPlayer player, String focusOrgId, boolean allowCreate) {
        String actor = player.getGameProfile().getName();
        StringBuilder out = new StringBuilder();
        var state = FreightWorldData.get(player.getServer()).state();
        if (!allowCreate && focusOrgId != null && !focusOrgId.isBlank()) {
            // Avoid copying the full organization map. Lookup trims IDs; the focus filter must not.
            var org = state.organization(focusOrgId).orElse(null);
            if (org != null && org.id().equals(focusOrgId)) appendIfMember(out, org, actor);
        } else {
            for (TradeOrganization org : state.organizations().values()) {
                appendIfMember(out, org, actor);
            }
        }
        return new OrgDataPayload(out.toString(), focusOrgId == null ? "" : focusOrgId, allowCreate);
    }

    private static void appendIfMember(StringBuilder out, TradeOrganization org, String actor) {
        if (org.isDissolved()) return;
        boolean leader = org.leaderId().equals(actor);
        var members = org.members();
        if (!leader && !members.contains(actor)) return;
        out.append(org.id()).append('|').append(org.name()).append('|').append(org.leaderId())
                .append('|').append(leader).append('|').append(String.join(",", members)).append('\n');
    }

    public static void sendData(ServerPlayer player, String focusOrgId, boolean allowCreate) {
        PacketDistributor.sendToPlayer(player, buildData(player, focusOrgId, allowCreate));
    }

    public static void handleAction(ServerPlayer player, String op, String orgId, String rawValue, boolean allowCreate) {
        FreightWorldData wd = FreightWorldData.get(player.getServer());
        String actor = player.getGameProfile().getName();
        String value = rawValue == null ? "" : rawValue.trim();
        String msg = "";
        String focusForReply = "";
        try {
            switch (op == null ? "" : op) {
                case "open", "refresh" -> {
                    focusForReply = orgId == null ? "" : orgId;
                }
                case "create" -> {
                    if (value.isEmpty()) {
                        msg = "请输入组织名称";
                    } else {
                        String id = "org-" + Long.toString(System.currentTimeMillis(), 36);
                        var r = wd.createOrganization(id, value, actor);
                        msg = r.success() ? "已创建组织：" + r.organization().name() : "创建失败：" + r.reason();
                    }
                }
                case "add_member" -> {
                    var org = wd.state().organization(orgId).orElse(null);
                    if (org == null) {
                        msg = "组织不存在";
                    } else if (!org.leaderId().equals(actor)) {
                        msg = "只有拥有者可以添加成员";
                    } else if (value.isEmpty()) {
                        msg = "请输入成员名称";
                    } else if (org.addMember(value)) {
                        wd.markDirty();
                        msg = "已添加成员：" + value;
                    } else {
                        msg = "添加失败（可能已是成员或权重无法分配）";
                    }
                }
                case "remove_member" -> {
                    var org = wd.state().organization(orgId).orElse(null);
                    if (org == null) {
                        msg = "组织不存在";
                    } else if (!org.leaderId().equals(actor)) {
                        msg = "只有拥有者可以移除成员";
                    } else if (value.equals(org.leaderId())) {
                        msg = "不能移除拥有者，请解散组织或转让";
                    } else if (org.removeMember(value)) {
                        wd.markDirty();
                        msg = "已移除成员：" + value;
                    } else {
                        msg = "成员不存在";
                    }
                }
                case "leave" -> {
                    var org = wd.state().organization(orgId).orElse(null);
                    if (org == null) {
                        msg = "组织不存在";
                    } else if (org.leaderId().equals(actor)) {
                        msg = "拥有者不能退出，只能解散组织";
                    } else if (org.removeMember(actor)) {
                        wd.markDirty();
                        msg = "已退出组织：" + org.name();
                    } else {
                        msg = "你不在该组织中";
                    }
                }
                case "dissolve" -> {
                    var r = wd.dissolveOrganization(orgId, actor);
                    msg = r.success() ? "已解散组织" : "解散失败：" + r.reason();
                }
                default -> msg = "未知操作";
            }
        } catch (RuntimeException e) {
            msg = "操作失败：" + e.getMessage();
        }
        if (!msg.isEmpty()) {
            player.displayClientMessage(Component.literal("组织：" + msg), false);
        }
        sendData(player, focusForReply, allowCreate);
    }
}

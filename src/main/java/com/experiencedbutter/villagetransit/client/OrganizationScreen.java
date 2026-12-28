package com.experiencedbutter.villagetransit.client;

import com.experiencedbutter.villagetransit.network.OrgActionPayload;
import com.experiencedbutter.villagetransit.network.OrgDataPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Organization management page (opened from the inventory button and trade station). */
public class OrganizationScreen extends Screen {

    private static final int W = 340, H = 200;
    private OrgDataPayload data;
    private final List<String[]> orgs = new ArrayList<>();
    private int selected;
    private EditBox input;
    private Button createButton;
    private int left, top;
    private String selectedNameLine = "";
    private String selectedOwnerLine = "";
    private List<String> selectedMemberLines = List.of();
    private String selectedRoleHint = "";

    public OrganizationScreen(OrgDataPayload data) {
        super(Component.literal("组织管理"));
        this.data = data;
        parse();
        refreshSelectionView();
    }

    public void update(OrgDataPayload newData) {
        this.data = newData;
        parse();
        if (!data.focusOrgId().isBlank()) {
            for (int i = 0; i < orgs.size(); i++) {
                if (orgs.get(i)[0].equals(data.focusOrgId())) selected = i;
            }
        }
        if (createButton != null) createButton.visible = data.allowCreate();
        if (selected >= orgs.size()) selected = Math.max(0, orgs.size() - 1);
        refreshSelectionView();
    }

    private void parse() {
        orgs.clear();
        for (String line : data.orgsText().split("\n")) {
            if (line.isBlank()) continue;
            String[] p = line.split("\\|", -1);
            if (p.length >= 5) orgs.add(p);
        }
    }

    private void refreshSelectionView() {
        if (selected < 0 || selected >= orgs.size()) {
            selectedNameLine = "";
            selectedOwnerLine = "";
            selectedMemberLines = List.of();
            selectedRoleHint = "";
            return;
        }
        String[] o = orgs.get(selected);
        boolean owner = Boolean.parseBoolean(o[3]);
        selectedNameLine = "名称：" + o[1];
        selectedOwnerLine = "拥有者：" + o[2] + (owner ? "（你）" : "");
        List<String> memberLines = new ArrayList<>();
        for (String member : o[4].split(",")) memberLines.add("· " + member);
        selectedMemberLines = memberLines;
        selectedRoleHint = owner
                ? "你是拥有者：可添加/移除成员、解散组织"
                : "普通成员：可查看并退出组织";
    }

    @Override
    protected void init() {
        super.init();
        left = (width - W) / 2;
        top = (height - H) / 2;
        input = new EditBox(font, left + 116, top + 140, 150, 14, Component.literal("name"));
        input.setHint(Component.literal(data.allowCreate() ? "输入组织名 / 成员名" : "输入成员名"));
        input.setMaxLength(64);
        addRenderableWidget(input);
        createButton = addRenderableWidget(Button.builder(Component.literal("创建组织"), b -> send("create", "", inputText()))
                .bounds(left + 116, top + 158, 54, 16).build());
        createButton.visible = data.allowCreate();
        addRenderableWidget(Button.builder(Component.literal("添加成员"), b -> send("add_member", currentId(), inputText()))
                .bounds(left + 174, top + 158, 54, 16).build());
        addRenderableWidget(Button.builder(Component.literal("移除成员"), b -> send("remove_member", currentId(), inputText()))
                .bounds(left + 232, top + 158, 54, 16).build());
        addRenderableWidget(Button.builder(Component.literal("退出组织"), b -> send("leave", currentId(), ""))
                .bounds(left + 116, top + 177, 54, 16).build());
        addRenderableWidget(Button.builder(Component.literal("解散组织"), b -> send("dissolve", currentId(), ""))
                .bounds(left + 174, top + 177, 54, 16).build());
        addRenderableWidget(Button.builder(Component.literal("刷新"), b -> send("refresh", "", ""))
                .bounds(left + 232, top + 177, 54, 16).build());
    }

    private String inputText() {
        return input == null ? "" : input.getValue().trim();
    }

    private String currentId() {
        return selected >= 0 && selected < orgs.size() ? orgs.get(selected)[0] : "";
    }

    private void send(String op, String orgId, String value) {
        PacketDistributor.sendToServer(new OrgActionPayload(op, orgId, value, data.allowCreate()));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(left, top, left + W, top + H, 0xFF1E2228);
        g.fill(left, top, left + W, top + 18, 0xFF2B3038);
        g.fill(left, top, left + W, top + 1, 0xFFC9A227);
        g.fill(left, top + H - 1, left + W, top + H, 0xFFC9A227);
        g.fill(left, top, left + 1, top + H, 0xFFC9A227);
        g.fill(left + W - 1, top, left + W, top + H, 0xFFC9A227);
        g.fill(left, top + 18, left + 108, top + H, 0xFF262B33);
        g.drawString(font, this.title, left + 8, top + 5, 0xFFE8E8E8, false);
        for (int i = 0; i < orgs.size() && i < 10; i++) {
            int y = top + 24 + i * 16;
            boolean hover = mouseX >= left + 6 && mouseX <= left + 104 && mouseY >= y && mouseY <= y + 15;
            g.fill(left + 6, y, left + 104, y + 15, i == selected ? 0xFF3E4754 : (hover ? 0xFF343C47 : 0xFF2B323C));
            g.drawString(font, orgs.get(i)[1], left + 10, y + 4, 0xFFE8E8E8, false);
        }
        if (orgs.isEmpty()) {
            g.drawString(font, "你还没有加入任何组织", left + 116, top + 34, 0xFF9A9A9A, false);
            g.drawString(font, "在下方输入名称并点击「创建组织」", left + 116, top + 50, 0xFF9A9A9A, false);
        } else {
            g.drawString(font, selectedNameLine, left + 116, top + 28, 0xFFE8E8E8, false);
            g.drawString(font, selectedOwnerLine, left + 116, top + 42, 0xFFE8E8E8, false);
            g.drawString(font, "成员：", left + 116, top + 58, 0xFFE8E8E8, false);
            int my = top + 70;
            for (String memberLine : selectedMemberLines) {
                g.drawString(font, memberLine, left + 122, my, 0xFFC9D4E0, false);
                my += 11;
                if (my > top + 120) break;
            }
            g.drawString(font, selectedRoleHint, left + 116, top + 124, 0xFF9A9A9A, false);
        }
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, "按 Esc 关闭", left + 8, top + H - 11, 0xFF9A9A9A, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double lx = mouseX - left, ly = mouseY - top;
        if (button == 0 && lx >= 6 && lx <= 104) {
            for (int i = 0; i < orgs.size() && i < 10; i++) {
                int y = 24 + i * 16;
                if (ly >= y && ly <= y + 15) {
                    selected = i;
                    refreshSelectionView();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No blur / dark mask.
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

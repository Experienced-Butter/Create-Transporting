package com.experiencedbutter.villagetransit.freight.box;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageStyles;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v0.4 freight package item: a Create {@link PackageItem} so Create's package logistics
 * (frogports, package ports, package entities, address matching) can carry and route it,
 * while our custom data component stores package id / order id / contents for settlement.
 */
public class FreightPackageItem extends PackageItem {

    private static final String PACKAGE_ID = "PackageId";
    private static final String ORDER_ID = "OrderId";
    private static final String TARGET = "TargetAddress";
    private static final String VIRTUAL = "Virtual";
    private static final String CONTENTS = "Contents";
    private static final String CARRIER_KIND = "FirstCarrierKind";
    private static final String CARRIER_ACTOR = "FirstCarrierActor";
    private static final String CARRIER_OWNER = "FirstCarrierOwner";
    private static final String CARRIER_DRIVER = "FirstCarrierDriver";

    public FreightPackageItem(Properties properties) {
        super(properties, PackageStyles.STYLES.get(0));
    }

    public static ItemStack create(String packageId, String orderId, String targetAddress, boolean virtual,
                                   Map<String, Integer> contents) {
        ItemStack stack = new ItemStack(com.experiencedbutter.villagetransit.registry.ModItems.FREIGHT_PACKAGE.get());
        CompoundTag tag = new CompoundTag();
        tag.putString(PACKAGE_ID, packageId);
        tag.putString(ORDER_ID, orderId);
        tag.putString(TARGET, targetAddress);
        tag.putBoolean(VIRTUAL, virtual);
        CompoundTag items = new CompoundTag();
        contents.forEach(items::putInt);
        tag.put(CONTENTS, items);
        setTag(stack, tag);
        // Make the package routable by Create's own frogport/package port address logic too.
        PackageItem.addAddress(stack, targetAddress);
        return stack;
    }

    private static void setTag(ItemStack stack, CompoundTag tag) {
        stack.update(DataComponents.CUSTOM_DATA, CustomData.EMPTY, data -> data.update(t -> t.merge(tag)));
    }

    private static CompoundTag tag(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    public static String packageId(ItemStack stack) { return tag(stack).getString(PACKAGE_ID); }
    public static String orderId(ItemStack stack) { return tag(stack).getString(ORDER_ID); }
    public static String targetAddress(ItemStack stack) { return tag(stack).getString(TARGET); }
    public static boolean virtual(ItemStack stack) { return tag(stack).getBoolean(VIRTUAL); }

    public static Map<String, Integer> contents(ItemStack stack) {
        return contents(tag(stack));
    }

    private static Map<String, Integer> contents(CompoundTag tag) {
        Map<String, Integer> out = new LinkedHashMap<>();
        CompoundTag items = tag.getCompound(CONTENTS);
        for (String key : items.getAllKeys()) {
            out.put(key, items.getInt(key));
        }
        return out;
    }

    public static boolean isPackage(ItemStack stack) {
        return packageTag(stack) != null;
    }

    private static CompoundTag packageTag(ItemStack stack) {
        if (!(stack.getItem() instanceof FreightPackageItem)) return null;
        CompoundTag data = tag(stack);
        return data.getString(PACKAGE_ID).isBlank() ? null : data;
    }

    /** One defensive component copy for a single slot read; never cache across stack changes. */
    static PackageView packageView(ItemStack stack) {
        CompoundTag data = packageTag(stack);
        return data == null ? null : new PackageView(data);
    }

    static final class PackageView {
        private final CompoundTag data;

        private PackageView(CompoundTag data) { this.data = data; }

        String packageId() { return data.getString(PACKAGE_ID); }
        String orderId() { return data.getString(ORDER_ID); }
        String targetAddress() { return data.getString(TARGET); }
        boolean virtual() { return data.getBoolean(VIRTUAL); }
    }

    /** Records the first carrier that takes this package out of its origin box (stored on the item). */
    public static void setFirstCarrier(ItemStack stack, com.experiencedbutter.villagetransit.freight.CarrierRef carrier) {
        if (stack == null || stack.isEmpty() || carrier == null) return;
        CompoundTag tag = new CompoundTag();
        tag.putString(CARRIER_KIND, carrier.kind().name());
        tag.putString(CARRIER_ACTOR, carrier.actorId());
        tag.putString(CARRIER_OWNER, carrier.structureOwnerId() == null ? "" : carrier.structureOwnerId());
        tag.putString(CARRIER_DRIVER, carrier.driverId() == null ? "" : carrier.driverId());
        setTag(stack, tag);
    }

    public static java.util.Optional<com.experiencedbutter.villagetransit.freight.CarrierRef> firstCarrier(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return java.util.Optional.empty();
        CompoundTag t = tag(stack);
        String kind = t.getString(CARRIER_KIND);
        if (kind.isBlank()) return java.util.Optional.empty();
        try {
            String actor = t.getString(CARRIER_ACTOR);
            String owner = t.getString(CARRIER_OWNER);
            String driver = t.getString(CARRIER_DRIVER);
            if (actor.isBlank()) return java.util.Optional.empty();
            return java.util.Optional.of(new com.experiencedbutter.villagetransit.freight.CarrierRef(
                    com.experiencedbutter.villagetransit.freight.CarrierRef.Kind.valueOf(kind), actor,
                    owner.isBlank() ? null : owner, driver.isBlank() ? null : driver));
        } catch (RuntimeException e) {
            return java.util.Optional.empty();
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CompoundTag freightTag = packageTag(stack);
        if (freightTag == null) {
            return;
        }
        tooltip.add(Component.translatable("tooltip.create_village_transit.freight_package.order",
                freightTag.getString(ORDER_ID)));
        tooltip.add(Component.translatable("tooltip.create_village_transit.freight_package.target",
                freightTag.getString(TARGET)));
        tooltip.add(Component.translatable("tooltip.create_village_transit.freight_package.contents",
                contents(freightTag).toString()));
    }
}

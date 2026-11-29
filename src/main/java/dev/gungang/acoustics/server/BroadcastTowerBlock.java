package dev.gungang.acoustics.server;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.*;
/** Map objective marker. The supplied model is decorative; gameplay HP is match-owned. */
public final class BroadcastTowerBlock extends BaseEntityBlock {
    private static final DeferredRegister<Block> BLOCKS=DeferredRegister.create(ForgeRegistries.BLOCKS,"gungang");
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,"gungang");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES,"gungang");
    public static final RegistryObject<BroadcastTowerBlock> BLOCK=BLOCKS.register("broadcast_tower",BroadcastTowerBlock::new);
    public static final RegistryObject<Item> ITEM=ITEMS.register("broadcast_tower",()->new BlockItem(BLOCK.get(),new Item.Properties()));
    public static final RegistryObject<BlockEntityType<Tower>> ENTITY=ENTITIES.register("broadcast_tower",()->BlockEntityType.Builder.of(Tower::new,BLOCK.get()).build(null));
    public static void register(net.minecraftforge.eventbus.api.IEventBus bus){BLOCKS.register(bus);ITEMS.register(bus);ENTITIES.register(bus);}
    public BroadcastTowerBlock(){super(Properties.copy(Blocks.IRON_BLOCK).strength(-1,3600000).noOcclusion().noCollission());}
    @Override public RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Tower(pos,state);}
    public static final class Tower extends BlockEntity {
        public int index,health,maximum;
        public Tower(BlockPos pos,BlockState state){super(ENTITY.get(),pos,state);}
        public void update(int index,int health,int maximum){this.index=index;this.health=health;this.maximum=maximum;setChanged();if(level!=null)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
        @Override public void load(net.minecraft.nbt.CompoundTag tag){super.load(tag);index=tag.getInt("Index");health=tag.getInt("Health");maximum=tag.getInt("Maximum");}
        @Override protected void saveAdditional(net.minecraft.nbt.CompoundTag tag){super.saveAdditional(tag);tag.putInt("Index",index);tag.putInt("Health",health);tag.putInt("Maximum",maximum);}
        @Override public net.minecraft.nbt.CompoundTag getUpdateTag(){return saveWithoutMetadata();}
        @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);}
        @Override public net.minecraft.world.phys.AABB getRenderBoundingBox(){return new net.minecraft.world.phys.AABB(worldPosition).inflate(3,256,3);}
    }
}

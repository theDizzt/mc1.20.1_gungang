package dev.gungang.acoustics.server;

import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/** Only identifiers cross from client to server; prices, balances and placement come from the match. */
public final class BaseDefenseShop {
    public record Row(String kind,String id,String name,String description,int price,int unlock,int stock,boolean owned,boolean available){}
    public record View(UUID session,boolean active,boolean open,boolean placed,long money,int wave,int seconds,boolean near,String message,int sequence,List<Row> rows){}
    public static void request(ServerPlayer p,UUID session,int sequence,String action,String kind,String id){
        if(p==null)return;var match=MatchManager.baseDefense();
        if(match==null||!match.session().equals(session)){
            GungangNetwork.send(p,new GungangNetwork.DefenseShopView(ServerFiles.GSON.toJson(new View(session,false,false,false,0,0,0,false,"경기가 종료되었거나 변경되었습니다.",sequence,List.of()))));return;
        }
        match.shopRequest(p,sequence,action,kind,id);
    }
    private BaseDefenseShop(){}
}

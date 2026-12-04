package dev.gungang.acoustics.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Keep retired definitions as editable backups outside the active category directories. */
final class LoadoutRetirements {
    static void migrate(Path root)throws IOException{
        try(var files=Files.list(root.resolve("sub_weapons"))){
            for(var file:files.filter(p->p.getFileName().toString().endsWith(".json")).toList()){
                var json=definition(file);
                // 83 was the stun baton (a TaCZ gun); 83 is now the life support Mk. II, which stays.
                if(json==null||!json.has("id")||!json.get("id").getAsString().equals("83"))continue;
                if(json.has("itemNbt")&&json.get("itemNbt").getAsString().contains("gungang:life_support_mk2"))continue;
                var archive=root.resolve("dummy/sub_weapons");Files.createDirectories(archive);
                var target=archive.resolve(file.getFileName());
                for(int suffix=1;Files.exists(target);suffix++)target=archive.resolve(file.getFileName()+".backup-"+suffix);
                Files.move(file,target);
            }
        }
        try(var files=Files.list(root.resolve("weapons"))){
            for(var file:files.filter(p->p.getFileName().toString().endsWith(".json")).toList()){
                var json=definition(file);
                // 38 was reworked from the magic book into the vampire knives: whatever ID a magic book definition
                // still holds (37, 38, 39 over its history), it goes to the archive as an editable backup.
                if(json==null||!json.has("itemNbt")||!json.get("itemNbt").getAsString().contains("gungang:magic_book"))continue;
                var archive=root.resolve("dummy/weapons");Files.createDirectories(archive);
                var target=archive.resolve(file.getFileName());
                for(int suffix=1;Files.exists(target);suffix++)target=archive.resolve(file.getFileName()+".backup-"+suffix);
                Files.move(file,target);
            }
        }
    }
    private static com.google.gson.JsonObject definition(Path file)throws IOException{
        if(!Files.isRegularFile(file)||Files.size(file)>65536)return null;
        try{
            var json=ServerFiles.GSON.fromJson(Files.readString(file),com.google.gson.JsonObject.class);
            if(json==null||!json.has("id")||!json.get("id").isJsonPrimitive()
                    ||json.has("itemNbt")&&!json.get("itemNbt").isJsonPrimitive())return null;
            return json;
        }catch(RuntimeException invalid){return null;} // The normal loader reports malformed definitions.
    }
    private LoadoutRetirements(){}
}

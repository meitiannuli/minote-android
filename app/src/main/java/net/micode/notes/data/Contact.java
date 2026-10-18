/*
 * Copyright (c) 2010-2011, The MiCode Open Source Community (www.micode.net)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.micode.notes.data;

import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.ContactsContract.Data;
import android.telephony.PhoneNumberUtils;
import android.util.Log;

import java.util.HashMap;

/**
 * 类名：Contact
 * 功能：根据电话号码查询系统通讯录中的联系人姓名，并对查询结果做缓存，避免重复查询
 * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class Contact {
    /** 联系人查询结果缓存：键为电话号码、值为联系人姓名，避免同一号码重复查询系统通讯录 */
    private static HashMap<String, String> sContactCache;
    /** 日志标签，便于在 Logcat 中过滤本类输出的日志 */
    private static final String TAG = "Contact";

    /** 查询联系人姓名的 SQL 条件模板：号码精确匹配、数据类型为电话号码、且号码来自 "+" 精确匹配的电话查询表 */
    private static final String CALLER_ID_SELECTION = "PHONE_NUMBERS_EQUAL(" + Phone.NUMBER
    + ",?) AND " + Data.MIMETYPE + "='" + Phone.CONTENT_ITEM_TYPE + "'"
    + " AND " + Data.RAW_CONTACT_ID + " IN "
            + "(SELECT raw_contact_id "
            + " FROM phone_lookup"
            + " WHERE min_match = '+')";

    /**
     * 功能说明：根据电话号码查询联系人姓名，优先返回缓存结果；未命中缓存时查询系统通讯录并写入缓存
     * @param context 应用上下文，用于获取系统 ContentResolver 以查询通讯录
     * @param phoneNumber 待查询的电话号码，作为匹配条件
     * @return 与号码匹配的联系人姓名，未匹配到时返回 null
     */
    public static String getContact(Context context, String phoneNumber) {
        // 缓存尚未初始化时先创建，保证后续读写缓存不出现空指针
        if(sContactCache == null) {
            sContactCache = new HashMap<String, String>();
        }

        // 命中缓存直接返回，避免重复查询系统通讯录数据库
        if(sContactCache.containsKey(phoneNumber)) {
            return sContactCache.get(phoneNumber);
        }

        // 用该号码的最短匹配串替换 SQL 模板中的 "+"，以匹配号码库中规范化存储的号码
        String selection = CALLER_ID_SELECTION.replace("+",
                PhoneNumberUtils.toCallerIDMinMatch(phoneNumber));
        // 通过系统通讯录的 Data 表查询联系人显示姓名
        Cursor cursor = context.getContentResolver().query(
                Data.CONTENT_URI,
                new String [] { Phone.DISPLAY_NAME },
                selection,
                new String[] { phoneNumber },
                null);

        // 游标非空且能移到第一条记录，说明该号码匹配到了联系人
        if (cursor != null && cursor.moveToFirst()) {
            try {
                // 取结果集第一列，即联系人显示姓名
                String name = cursor.getString(0);
                // 把查询结果写入缓存，后续相同号码可直接命中
                sContactCache.put(phoneNumber, name);
                return name;
            } catch (IndexOutOfBoundsException e) {
                // 游标列访问越界时记录日志并返回 null，不让异常导致崩溃
                Log.e(TAG, " Cursor get string error " + e.toString());
                return null;
            } finally {
                // 无论查询成功与否都要关闭游标，防止数据库连接泄漏
                cursor.close();
            }
        } else {
            // 未匹配到联系人时记录日志并返回 null
            Log.d(TAG, "No contact matched with number:" + phoneNumber);
            return null;
        }
    }
}

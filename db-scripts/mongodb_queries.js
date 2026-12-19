// MongoDB Shell (mongosh) script - Database: shop_nosql (port 27018 in Docker)
// Chay: mongosh "mongodb://127.0.0.1:27018/shop_nosql" db-scripts/mongodb_queries.js

use("shop_nosql");

// 1. Tao index cho hieu nang truy van
db.product_reviews.createIndex({ productId: 1, createdAt: -1 });
db.product_questions.createIndex({ productId: 1, createdAt: -1 });

// 2. CRUD: Insert du lieu mau JSON
db.product_reviews.insertOne({
  productId: "DEMO_SKU_001",
  accountId: NumberLong(2),
  authorName: "Nguyen Van An",
  rating: 5,
  title: "San pham rat tot cho gia dinh",
  comment: "Chat lieu ben dep, dong goi can than.",
  pros: ["Ben dep", "Gia hop ly"],
  cons: [],
  tags: ["gia-dung", "chat-luong"],
  imageUrls: [],
  verifiedPurchase: true,
  helpfulCount: 3,
  helpfulVoterIds: [NumberLong(2)],
  createdAt: new Date(),
  updatedAt: new Date()
});

// 3. Loc, tim kiem, sap xep
db.product_reviews.find({
  rating: { $gte: 4 },
  verifiedPurchase: true
}).sort({ helpfulCount: -1, createdAt: -1 }).limit(10);

// 4. Update (them cau tra loi nhung vao Embedded Document product_questions)
db.product_questions.insertOne({
  productId: "DEMO_SKU_001",
  accountId: NumberLong(2),
  authorName: "Nguyen Van An",
  question: "San pham co chiu nhiet tot khong?",
  answers: [
    {
      id: "ans-1",
      accountId: NumberLong(1),
      authorName: "Quan tri vien Shop",
      role: "ADMIN",
      content: "San pham chiu nhiet len den 120 do C va an toan khi dung hang ngay.",
      createdAt: new Date()
    }
  ],
  createdAt: new Date()
});

// 5. Aggregation Pipeline: Thong ke diem trung binh va so danh gia theo tung san pham
db.product_reviews.aggregate([
  {
    $group: {
      _id: "$productId",
      totalReviews: { $sum: 1 },
      averageRating: { $avg: "$rating" },
      verifiedCount: { $sum: { $cond: ["$verifiedPurchase", 1, 0] } }
    }
  },
  { $sort: { totalReviews: -1, averageRating: -1 } },
  { $limit: 10 }
]);

// 6. Backup / Restore / Export (chay tu terminal)
// Export JSON: mongoexport --uri="mongodb://127.0.0.1:27018/shop_nosql" --collection=product_reviews --out=reviews_backup.json --jsonArray
// Backup BSON: mongodump --uri="mongodb://127.0.0.1:27018/shop_nosql" --out=./mongo_backup
// Restore:     mongorestore --uri="mongodb://127.0.0.1:27018/shop_nosql" ./mongo_backup/shop_nosql
